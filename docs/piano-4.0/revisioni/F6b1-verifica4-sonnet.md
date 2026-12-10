# F12.pampai.6b1 · Verifica 4 (Sonnet) · Il giro di correzioni dopo il collaudo sul Tab S9

- **Cosa ho rivisto:** `git diff 4357243..0ba2ed5` (26 file) sul ramo `f12/6b1-pagina-risposta-aptica`.
- **Come:** ho letto il codice, le prove e il sottomodulo `engine/` (R36, `9ef28de4`). Non ho lanciato Gradle e non ho
  toccato il codice. Dove scrivo «ho simulato» ho rifatto a mano, in un piccolo script a parte, la regola pura di
  `FollowRepairRule` con la stessa sequenza che farebbe un dito vero.
- **Gravità:** **bloccante** = rompe una regola (DC-1) o all'utente sembra rotto; **da correggere** = un difetto vero ma non
  grave; **nota** = dettaglio.

---

## Rilievi

### 1 · **bloccante** · `ChatFollowRepair.kt:55` e `:58–60` · Dopo un dito che risale, il ripiego riporta in fondo

**Cosa succede.** `FollowRepairRule.sample` toglie il segno `touched` appena la lista è a meno di 48 dp dal fondo:

```
if (touched && distance != null && distance <= slackPx) touched = false      // riga 55
```

Ma un dito che risale comincia **sempre** vicino al fondo. La sequenza vera è:

1. il dito comincia a trascinare: `onDrag()` mette `touched = true`;
2. i primi fotogrammi hanno la lista ancora a 8, 20, 40 dp dal fondo: la riga 55 rimette `touched = false`;
3. la lista passa i 48 dp: l'engine spegne il seguito (`FluidFollowRule.decide`, `FluidFollowBottom.kt:85`);
4. `sample` vede «prima acceso, adesso spento, nessun dito» e mette `lost = true` (riga 58);
5. il dito si stacca (o il lancio finisce): `scrolling = false`, e `sample` restituisce `true` (riga 60).
   `FollowRepair` mette `scroll.follow = true` e fa `jumpToEnd()` (`ChatFollowRepair.kt:81–86`).

Ho simulato questa sequenza (distanze 8, 20, 40, 70, 120, 200, 260 con il dito, poi rilascio a 260): il ripiego scatta al
rilascio. **Chi sta rileggendo viene riportato in fondo appena stacca il dito.** È l'opposto di DC-1 («se l'utente risale
anche di poco, si ferma dove sta guardando») e sembrerebbe un difetto della pagina a ogni scorrimento verso l'alto.

**Perché le prove non lo vedono.** `ChatPageTest.followLostByEngineScrollIsRestored` (righe 301–309 della prova) chiama
`onDrag()` e poi passa **subito** a `distance = 900`. Nessun campione fra 0 e 48 dp: quello che la riga 55 cancella non
c'è mai. Con un dito vero ci sono sempre campioni lì in mezzo.

**Come correggerlo.**
- Il dito deve contare finché il gesto non è finito *e* si è fermi in fondo. Sostituire la riga 55 con
  `if (follow && !scrolling) touched = false` (fermo in fondo, col seguito acceso: il gesto è chiuso). Così `touched`
  resta acceso durante e dopo la risalita, e si spegne solo quando si torna in fondo (o con `onReveal`).
- Rifare la prova di `FollowRepairRule` con la sequenza vera: `onDrag()` e poi campioni a 8, 20, 40, 70, 120, 200 dp con
  `follow` che diventa falso, poi rilascio. Deve restare `false` fino in fondo.
- Aggiungere una prova sulla pagina vera: `performTouchInput { swipeDown() }` sulla lista partendo dal fondo, attendere la
  fine, e controllare che la lista **non** sia tornata in fondo.

### 2 · **bloccante** · `ChatFollowRepair.kt` (tutto) · La causa dichiarata non regge alla lettura dell'engine, e nessuna prova mostra che il ripiego serva

Il report (§ 14.1, punto 2) e il commento in testa al file dicono che l'engine spegne il seguito «quando scorre lui
stesso» (il salto animato dopo l'invio). Ma in `FluidFollowBottom.kt:213–236` lo scorrimento animato
(`guarded { list.toEnd(...) }`, `ChaseGrowth`) gira **dentro** la `collect` di `snapshotFlow`: finché dura, quella
`collect` è ferma e `snapshotFlow` conserva solo l'ultimo cambiamento. Il campione con `scrolling = true` e distanza grande
non arriva a `decide` durante lo scorrimento dell'engine. A scorrimento finito il campione ha `scrolling = false`, e con
`follow = true` e `grew` la regola sceglie `ChaseGrowth`, non lo spegnimento. Quindi l'effetto «il seguito si spegne da
solo» **non esce dal codice dell'engine come è scritto**. Il report stesso dice «l'ho dedotta, non l'ho vista succedere»
e che le due prove sulla pagina vera (`oneRowOfFailureButtonsAboveField`, `twoRowsOfFailureButtonsAboveField`) **passano
anche senza il ripiego**.

Risultato: un codice nuovo, con un difetto che rompe DC-1 (rilievo 1), per una causa non provata. Se la lettura sopra è
giusta, il difetto C9/C10/C12 (la seconda fila di tasti dietro il campo) ha un'altra causa, e il ripiego non lo cura.

**Come correggerlo.** Non unire `ChatFollowRepair.kt` finché la causa non è vista sul Tab. Due strade:
- togliere `FollowRepair(scroll)` da `ChatRoute.kt:204` e il file, tenere le due prove sulla pagina vera come guardia, e
  riprodurre C9/C10/C12 con un registro (seguito, distanza, `isScrollInProgress`, altezza dell'ultimo item a ogni campione)
  per trovare la causa vera;
- oppure tenere il ripiego solo dopo aver corretto il rilievo 1 e il rilievo 3, **e** dopo aver visto sul Tab, nel
  registro, l'istante in cui il seguito si spegne senza dito.

### 3 · **da correggere** · `ChatFollowRepair.kt:76` · Anche i gesti senza `DragInteraction` vengono «riparati»

Il ripiego riconosce solo `DragInteraction.Start`. Una risalita fatta con la rotella del mouse o il trackpad (la Tab S9 si
usa spesso con la tastiera-cover), con le azioni di scorrimento di TalkBack, o con il focus di TalkBack che porta in vista
un messaggio sopra, non passa da lì. L'engine spegne il seguito (`decide`, riga 85), e il ripiego lo riaccende e riporta in
fondo: stesso effetto del rilievo 1, per un pubblico più piccolo (e proprio quello che dipende da TalkBack).

**Come correggerlo.** Armare il ripiego solo quando c'è una **prova positiva** di uno scorrimento dell'engine: per esempio
solo se, nell'ultimo secondo, `scroll.reveals` è cambiato o `totalItemsCount` è cresciuto con il seguito acceso. In tutti
gli altri casi lasciare fare all'engine. (Se si toglie il ripiego, come al rilievo 2, questo rilievo cade.)

### 4 · **da correggere** · `ChatViewModel.kt:579` + `ReplyHaptics.kt:96` · Tick a vuoto quando si riapre una chat con la risposta già finita

`answeringText` ora dà anche il testo di `Done`. `ownedState` (riga 409) diventa `Idle` quando si apre un'altra
conversazione e torna `Done(testo)` quando si riapre quella dell'ultima risposta (`owns`, riga 1438: lo stato del runtime
resta `Done` finché non parte una domanda nuova). La chat resta composta, quindi la coroutine dei tick non riparte e **non
vale la regola «il primo valore non suona»**: arriva `null` e poi il testo intero, che `onText` conta tutto come nuovo. Dopo
250 ms suonano da 1 a 3 `FrequentTick` per un testo già a schermo. Il brief (§ 7.1) dice invece che riaprire dopo una
risposta finita **non vibra**. Succede anche con la conversazione «espansa» dall'overlay.

**Come correggerlo.** Nel ViewModel, dare il testo di `Done` solo se lo stato di prima era occupato: per esempio
`ownedState.scan(...)` che ricorda lo stato precedente e restituisce `state.answer` solo se `previous?.isBusy == true`,
altrimenti `null`. Una prova: `Idle → Done(testo)` non deve dare tick; `Working → Done(testo)` sì.

### 5 · **nota** · `ReplyHapticsTest.kt` (`shortReplyWithDoneTicks`) e `ReplyTickerTest.kt` (`shortAnswerWithDoneStillTicks`) · Non provano il caso visto sul Tab

Nel Tab la risposta corta arriva **in un pezzo solo con `Done`**, senza `Answering` prima. Tutte e due le prove mandano
prima `Answering(testo intero)` e poi `Done`. Cadono comunque senza la correzione (con `Done → null` i dovuti si perdono),
quindi la correzione è coperta, ma il caso vero (`Working → Done(testo)`) no. Aggiungere un caso senza `Answering`.

### 6 · **nota** · `ReplyTicker.kt:41` · Il testo finale di `Done` è contato una volta sola: giusto, con un'avvertenza

`text.startsWith(seen)` conta solo la coda nuova; se il testo finale non continua l'ultimo pezzo, conta solo i caratteri in
più (mai sotto zero). Non ho trovato un caso in cui un carattere sia contato due volte. Il tetto di uno ogni 84 ms sta in
`poll` (righe 66–72) e regge. Due avvertenze: **(a)** per una risposta corta i tick cominciano 250 ms **dopo** `ReplyReady`,
cioè dopo il colpo di «fine» (per le lunghe era già così, ma lì il colpo viene alla fine dei tick): da sentire sul Tab.
**(b)** Il registro dà 83 ms fra due tick: il tetto del ticker è sull'orologio del ticker, quello del registro ha il
jitter dell'engine. Se serve garantire 84 ms «misurati», portare `MinGapMillis` a 86.
Gli interruttori sono rispettati: con `Off`, o con `Auto` e «Riduci animazioni» acceso, `ticks` è falso e l'effetto esce
subito (`ReplyHaptics.kt:73–74`); con `On` e movimento ridotto i tick sono `immediate` (DC-1b come dichiarato).

### 7 · **da correggere** · `ChatSteps.kt:44–50` · Una risposta con ragionamento perde il blocco senza che nessuno l'abbia deciso

Senza strumenti, `fromRun` dà zero passi: giusto per «niente da raccontare» (C7b, C8b). Ma anche una risposta di un modello
che ha davvero ragionato per 20 secondi (livello di ragionamento alto, livello `deepModel`) non ha più «Ci ho lavorato 21 s»
a chat riaperta, mentre mentre lavora il blocco c'era. Il run non salva il testo del ragionamento, quindi non si può
mostrarlo, ma la durata è vera. Il brief (§ 4.2) vuole il blocco per «uno strumento **o un ragionamento**».
Una risposta con ricerca web **tiene** il blocco (la ricerca è uno strumento, `run.tools`). Non ho verificato le risposte
della ricerca approfondita (`ResearchRunner`): se non lasciano tracce in `run.tools`, perdono anche loro il blocco.
Una risposta con solo l'interpretazione di un'immagine (`runHasSteps` vero, passi vuoti) ora non ha blocco.

**Come correggerlo.** Chiedere ad Alessio se «ragionamento vero» (livello alto o `tierReached` profondo) deve tenere
il blocco con un passo generico «Ho ragionato» e la durata vera. Se sì, farlo in `fromRun`; se no, scriverlo nel report.
`ChatSteps.done` (righe 59–68) per i passi di strumento va bene (toglie solo i puntini finali). Il ramo «pensiero senza
riassunto» di `done` oggi non è raggiunto da nessun chiamante di produzione (solo dalla prova).

### 8 · **nota** · `AriaFailures.kt:182–188` · Frase che si contraddice dopo l'istante

Passato l'istante, il caso `LIMIT_DAY` dice «Dovrebbero essere già tornate. Puoi aspettare, o aggiungere la chiave di un
altro servizio.»: il «Puoi aspettare» non ha più senso. Meglio «Puoi riprovare, o aggiungere la chiave…».
`retryAtMillis` e i JSON vecchi sono a posto: il campo ha il valore di serie `null` (`ConversationsRepository.kt`), un JSON
senza il campo si legge (provato da `oldFailureJsonWithoutInstantReads`), e senza istante la frase resta quella di prima.
L'istante è sull'orologio di parete (come tutto `AssistantEngine`). Se l'orologio viene portato **indietro**, la frase può
dire «circa 8.000 ore»: scartare un istante a più di 24 ore da adesso (frase senza tempo). Da viva e da salvata la frase è
la stessa a meno di uno scarto di pochi secondi fra l'istante del motore e quello preso dalla chat (`failedAt`), che può
cambiare il «circa N min» di un minuto sul confine.

### 9 · **nota** · `ChatMessages.kt:299` e `:569` · L'ora del fallimento può slittare in avanti

`failedAt = remember(failedLive) { System.currentTimeMillis() }` ricalcola l'ora se la riga esce dalla composizione e
rientra (lista che ricicla): il conto riparte da «circa 7 min». Si assesta appena arriva il run (`run.failure.retryAtMillis`
ha la precedenza, `FailureActions.kt:32`). Va bene; ho segnato per ricordarlo. `rememberWallMinute` (`FailureActions.kt:43`)
si ferma da sola quando l'istante passa e a riposo non gira, ma ricompone tutto `AssistantMessage` una volta al minuto per
un messaggio `LIMIT_DAY` visibile: costo piccolo.

### 10 · **nota** · `ChatViewModel.kt:633–638` e `FreeOnlyStartupStep.kt:96` · Lettura e scrittura della scelta non sono atomiche

Le due correzioni (rileggere subito prima di scrivere; `NonCancellable` per `tipShown`) chiudono la causa vera: il catalogo
lento. Resta una finestra piccolissima: `current()` poi `setModelStyle()` di due scrittori diversi possono intrecciarsi, e
l'ultimo che scrive vince con la copia vecchia dell'altro campo. Succede solo se i due partono nello stesso istante
all'avvio. Strada pulita: un `updateModelStyle { }` atomico nell'engine (richiesta). `ChatViewModel.markTipShown` con
`launch(NonCancellable)` esce dallo scope del ViewModel di proposito: va bene, dura un attimo.

### 11 · **nota** · `ChatRoute.kt:454`, `ChatViewModel.kt:599` · Il consiglio legato alla versione

`tipAnchor` tiene l'id della **versione** mostrata (`shown.id`). Con le frecce ‹ › il consiglio sparisce passando a un'altra
versione e riappare tornando a quella; se la risposta viene rifatta con «Rigenera», la card non c'è più e non si può
chiudere (resta comunque `tipShown = true`, quindi non torna al riavvio). `FluidModelTip` non ricompare in un'altra risposta
e non torna dopo il riavvio: è quello che chiedeva il § 5.2. Nessuna scrittura della scelta cancella `tipShown`: ho cercato
tutti gli scrittori (`FreeOnlyStartupStep`, `markTipShown`, `applyModelStyle`, `saveModelStyle`); gli ultimi due scrivono la
scelta tenuta dalla UI, che ha `tipShown = true` dalla prima comparsa.

### 12 · **nota** · `AnswerHeader.kt:263–271` e `:232–242` · Righe di stato

- `rememberSteadySteps` gira per ogni intestazione di ogni messaggio (anche quelli chiusi, con la lista vuota): un
  `LaunchedEffect` che finisce subito. Costo trascurabile; si può saltare se `steps` è vuota e non c'è stato vivo.
- Un passo nuovo aspetta 120 ms; se ne arrivano più veloci di 120 ms l'uno dall'altro la riga resta sull'ultimo passo
  fermo (nessun lampeggio, ma anche nessun avanzamento). Va bene per la regola scelta; ricordarlo.
- `WorkingSteps` con `durationScale = 0f` spegne solo i movimenti dentro la riga (`LocalFluidMotionPolicy` è statica e uguale
  per valore). Non c'è un ciclo che gira a vuoto: con il movimento ridotto la pulsazione del glifo e l'apertura animata sono
  spente (`FluidSymbolEffect.kt:776`, `FluidAssistantStatusRow.kt:342–348`). Costo dichiarato nel report: ok.

### 13 · **nota** · `ChatMessages.kt:470–475` e `:508–514` · Larghezza del conto

`rememberAutoRetryWidth` misura 90 frasi alla prima comparsa della riga (la cache del misuratore ne tiene 16): qualche
millisecondo una tantum sul filo principale. E `maxLines = 1` senza `overflow` taglia il conto se al 200 % di testo la
frase più larga non ci sta in una riga (prima andava a capo). Togliere `maxLines = 1` (il `widthIn(min)` basta a tenere
fermo «Annulla») e misurare solo le tre frasi che contano («Riprovo fra 8 s», «… 8 min 8 s», «… 1 min 8 s»; con cifre
tabulari le larghezze coincidono).

### 14 · **nota** · `AriaFailures.kt:153–160` · Due KDoc di fila

Sopra `fun text` ci sono due blocchi `/** … */`: il primo (`limited`, `inChat`) resta orfano. Unirli.

### 15 · Fuori perimetro: **a posto**

Nel diff non ci sono `engine/`, il manifest né lo schema di Room: `PAMPAI_DB_VERSION` resta 14 e `retryAtMillis` sta nel
JSON di `groupsJson`. I nomi `@Test` nuovi sono tutti sotto i 50 caratteri (il più lungo, `returnInstantSurvivesSaveAndReload`,
ne ha 34).

---

## Le prove: cosa misurano

| Prova | Misura il comportamento? | Cade senza la correzione? | Note |
|---|---|---|---|
| `StatusRowTest.countdownRowNeverEmptiesEachSecond`, `phaseChangeKeepsWords` | sì, sui pixel disegnati | sì, secondo il report | Soglie larghe (60 % e 40 %) ma giuste; niente tempo reale (orologio fermo a mano) |
| `StatusRowTest.stepOfAnInstantDoesNotFlash`, `pearlCentredOnStatusRow` | sì | sì | |
| `ChatPageTest.followLostByEngineScrollIsRestored` | **no**: prova la regola con una sequenza che un dito vero non fa | passa, e nasconde il rilievo 1 | Rilievo 1 |
| `ChatPageTest.oneRow…`, `twoRows…AboveField` | sì (pagina vera) | **no**, passano anche senza il ripiego | Rilievo 2: non provano che il ripiego serva |
| `FailureRowsTest.cancelStaysPutWhileCountdownFalls` | sì (posizione di «Annulla» a 74, 38, 90, 1 s) | sì | Larghezza fissa 380 dp, nessun testo grande |
| `AriaFailuresTest.dayReturnCountsFromInstant`, `FailureReturnTimeTest` | sì | sì | Manca un istante lontano nel futuro (rilievo 8) |
| `ModelTipTest.tipStaysUnderItsAnswerNotTheNext`, `tipGoneAfterRestartOnSameStore` | sì | sì | |
| `FreeOnlyStartupStepTest.tipShownKeptWhileCatalogueLoads` | sì (scrive `tipShown` mentre il catalogo carica) | sì | |
| `ChatStepsTest.noWorkedBlockWithoutTools`, `finishedStepsReadAsDone` | sì | sì | |
| `ReplyTickerTest.shortAnswerWithDoneStillTicks`, `ReplyHapticsTest.shortReplyWithDoneTicks` | sì | sì | Non provano `Working → Done` senza `Answering` (rilievo 5) |

Nessuna prova nuova usa il tempo reale: le coroutine usano `TestScope`/`mainClock`. Non ho visto prove instabili per
l'ordine.

---

## Verdetto: **NON UNISCE**

**Perché:** `ChatFollowRepair.kt` rompe DC-1 (rilievo 1: chi risale col dito viene riportato in fondo al rilascio) e si
regge su una causa che il codice dell'engine non conferma (rilievo 2). È un difetto che si vede subito su ogni scorrimento
verso l'alto.

**Per riaprire:**
1. Togliere `FollowRepair(scroll)` e il file (consigliato), oppure correggere la riga 55 e rifare la prova con la sequenza
   vera (rilievi 1 e 3) **e** mostrare nel registro del Tab la causa vera del punto 2.
2. Rilievo 4 (tick a vuoto riaprendo una chat): correggerlo nel ViewModel, con una prova.
3. Rilievo 7: decidere con Alessio se il ragionamento vero tiene il blocco.

Il resto (`retryAtMillis`, consiglio, `FreeOnlyStartupStep`, tick, riga di stato, «Annulla» fermo) è corretto nelle parti
che ho potuto controllare e può restare così, con le note sopra.
