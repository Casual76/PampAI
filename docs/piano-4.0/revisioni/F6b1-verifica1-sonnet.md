# F12.pampai.6b1 — Verifica 1 (taglio: chi usa l'app, e la forza delle prove)

- **Ramo:** `f12/6b1-pagina-risposta-aptica`, punta `bad30f9`, diff `origin/main...HEAD`.
- **Chi:** revisore indipendente (Sonnet 5.5), giro 1. Non ho modificato codice e non ho fatto commit.
- **Come ho lavorato:** ho letto il brief, le decisioni DC-1/DC-1b, il report e il codice dei file nuovi o toccati (errori,
  aptica, riprovo, bolle, pagina, impostazioni, «Dalle app»). Ho letto una per una le prove nuove. **Non ho eseguito niente**
  (né le prove né l'app): quello che dico sul comportamento viene dalla lettura del codice e va confermato nel collaudo.
  Dove non sono sicuro lo scrivo.

## Verdetto: **SI UNISCE**

Nessun difetto che rompa i dati, la sicurezza, i permessi o le decisioni di Alessio. DC-1 e DC-1b sono rispettate nel
codice (tick al massimo uno ogni 84 ms, spenti con «Riduci animazioni» salvo l'interruttore, tick di fine/errore/attesa
sempre). Room, engine, manifest e `piano.md` sono davvero intatti.

**Però** i rilievi 1–4 sono di serie «da sistemare prima della finestra sul Tab»: toccano cose che l'utente incontra davvero
(la rotazione, la prima freccia dopo «Rigenera», il prezzo del modello) e un buco di prova su «Rigenera». Costano poco e
farebbero sprecare una finestra di collaudo se restassero. Non li chiamo bloccanti perché nessuno rovina l'app: peggiorano
un comportamento, non lo rompono.

---

## A. Rilievi sul codice (utente e accessibilità)

Tutti **non bloccanti**, in ordine di importanza.

### 1. La rotazione del Tab uccide il riprovo da solo, in silenzio, e lo consuma — non bloccante (alta)
- **Dove:** `ChatRoute.kt:136-141` (osservatore `ON_STOP` e `onDispose` chiamano `onChatHidden()`),
  `ChatViewModel.kt:750` (`onChatHidden` fa `retryClock.cancel()`), `ChatViewModel.kt:517` (`retriedQuestions += questionId`
  si scrive **prima** di far partire il conto). L'app non dichiara `configChanges`
  (`app/src/main/AndroidManifest.xml:40`), quindi ruotare ricrea l'activity.
- **Cosa succede:** Groq dà 75 s. Compare «Riprovo fra 75 s · Annulla». La persona ruota il tablet (succede, il conto dura più
  di un minuto). Il conto sparisce, nessuna frase lo dice, e la domanda non sarà mai più riprovata da sola (era «una volta
  per domanda»). Resta la frase fissa «riprova fra 75 s» e il tasto «Riprova».
- **Correzione:** segnare la domanda come «già riprovata» solo quando il riprovo scatta (nella `onFire`), non quando parte il
  conto; e far fermare il conto a `onChatHidden` solo se l'app va davvero in secondo piano (non per una ricreazione:
  `isChangingConfigurations`), oppure riarmarlo in `onChatVisible` se la domanda è ancora la stessa.
- **Prova che manca:** `AutoRetryTest` prova «chat dietro» solo prima del fallimento (`noRetryWithTheChatInBackground`). Serve
  una prova «chat nascosta e poi di nuovo visibile a metà conto».

### 2. La prima freccia ‹ › dopo una «Rigenera» non sfuma: scatta — non bloccante
- **Dove:** `VersionSwitcher.kt:108` e `ChatRoute.kt:413`. `cut = message.id == liveId`. Finita la risposta, lo stato vivo
  resta `Done` e `liveId` resta sull'id della versione nuova. Toccando ‹ si mostra la versione vecchia: `message.id` cambia
  **e** `cut` passa da vero a falso nello stesso momento, quindi il posto passa dal ramo `key(message.id)` ad
  `AnimatedContent` appena nato, che non ha una versione di partenza da sfumare: cambia di colpo. Il crossfade promesso
  («le frecce restano col crossfade») c'è solo dalla seconda freccia.
- **Prova che non lo vede:** `ChatBubblesTest.regenerateCutsArrowsCrossfade` cambia `cut` in un passo e il messaggio in un
  altro; nella strada vera cambiano insieme.
- **Correzione:** decidere «taglia o sfuma» dal tipo di cambio (nasce una versione viva nuova vs. si sceglie una versione già
  scritta), non da `message.id == liveId`; per esempio `cut` vero solo finché il messaggio è `PENDING/STREAMING` oppure alla
  prima comparsa di quell'id. Tenere un solo ramo e dare ad `AnimatedContent` la transizione nulla quando si taglia.
- **Effetto collaterale dello stesso codice** (da guardare nel collaudo, non una correzione): quando parte la domanda dopo,
  `liveId` cambia, `cut` torna falso e la risposta di prima viene **ricreata** (altro ramo): può lampeggiare e si perde lo
  stato aperto/chiuso di «Ci ho lavorato N s».

### 3. Il prezzo del modello: un modello senza dati dice «Gratis, con un tetto al giorno» — non bloccante (alta)
- **Dove:** `ExactModelPicker.kt:44-46` (`modelDetail`): `info` può essere `null` (catalogo non ancora caricato, modello fuori
  catalogo, servizio senza chiave) e `FluidModelWords.cost(null, quota = null)` risponde `costFreeTier`
  (`FluidModelWords.kt`, ultimo ramo del `when`).
- **Perché pesa:** il brief dice «mai un numero inventato». Qui non è un numero, ma è una promessa di gratuità falsa per un
  modello che potrebbe costare (OpenRouter a pagamento).
- **Correzione:** con `info == null` non scrivere il prezzo, o scrivere «Prezzo non noto». `ModelWordsTest` lo conferma
  senza volerlo: accetta `costFreeTier` per un modello senza prezzo (`ModelWordsTest.kt:45`). Aggiungere il caso «modello fuori
  catalogo».

### 4. «Usa ‹servizio›» può rimbalzare fra due servizi che sono già al limite — non bloccante
- **Dove:** `FailureActions.kt:49-53`, e `AssistantTexts.tried` (`AssistantTexts.kt:86`) che nasce dai cambi del run.
- **Cosa succede:** Groq è al limite del giorno → «Usa Gemini» → Gemini fallisce (frase neutra, «Usa …») → la nuova risposta
  non ha cambi nel suo run, quindi `tried` è vuoto e il tasto propone di nuovo **Groq**, che ha appena fallito. La persona
  gira in tondo e la frase «Sono al limite Groq e Gemini» (`AriaFailures.kt:137`) non compare mai.
- **Correzione:** per escludere i servizi già provati guardare anche le versioni sorelle fallite della stessa domanda
  (stesso `parentId`), o tenere un elenco dei servizi provati nella domanda. Se tutti i servizi pronti hanno già fallito,
  niente «Usa …» e la frase dice che sono tutti al limite.
- **Nota collegata (nit):** `AriaFailures.kt:137` dice «Sono al limite X e Y» ogni volta che i servizi provati sono due o
  più e l'ultimo errore è un limite, anche se il primo ha passato la mano per un altro motivo (`SwitchReason.SERVER`,
  `TIMEOUT`…). Basterebbe contare solo i cambi con motivo `RATE_LIMITED`.

### 5. Le frasi dei limiti: due cose da aggiustare — non bloccante
- **«al limite per un minuto: riprova fra 75 s»** (`AriaFailures.kt:140`): detto così si contraddice (un minuto, poi 75
  secondi) e proprio il riprovo da solo scatta tra 61 e 90 s. Meglio «ha raggiunto il limite al minuto» o togliere «per un
  minuto» quando l'attesa supera 60 s.
- **Secondi nudi oltre un minuto** (`AriaFailures.kt:140, 145`): «riprova fra 400 s» non si legge. `durationWords` esiste già
  ed è usata solo nel caso del giorno. Sopra i 90 s dire i minuti, come fa il caso del giorno.
- **La cifra resta ferma** mentre il conto scende: sotto la risposta c'è «riprova fra 75 s» (frase fissa) e accanto «Riprovo
  fra 40 s» (conto vivo). Dopo mezzo minuto i due numeri si contraddicono. Mentre il conto è attivo la frase fissa può non
  dire il tempo.
- **Il tasto «Annulla»** (`ChatMessages.kt:438`) per TalkBack è solo «Annulla»: «Annulla il riprovo» è più chiaro.
- **«Il modello senza chiave»** (`NO_KEYS`): la frase dice «aggiungine una nelle impostazioni» ma non c'è il tasto
  «Apri le chiavi» (`AriaFailures.kt:52`, `offersKeys` vale solo per giorno e chiave rifiutata). Una frase che dice cosa fare
  dovrebbe avere il tasto che lo fa. Aggiungere `NO_KEYS` a `offersKeys`.

### 6. TalkBack: la riga di stato può annunciare ogni secondo durante l'attesa — non bloccante (da provare)
- **Dove:** `AnswerHeader.kt:151,159` (`liveRegion = Polite` sulla riga di stato) e `ChatSteps.kt:77` (`LiveSteps` aggiorna
  l'ultimo passo a ogni secondo di `WaitingRateLimit`: «Groq è al limite: riprovo fra 19 s», «… 18 s», …).
- **Rischio:** TalkBack può leggere ogni secondo per 60 s, due volte. Non l'ho potuto provare. Idea: tenere il numero fuori
  dall'annuncio (descrizione senza secondi) oppure togliere la regione viva quando il passo è un'attesa; il numero resta
  visibile.
- **Il riprovo da solo** (`ChatMessages.kt:431-437`) non annuncia niente a chi usa TalkBack: né che parte il conto, né che sta
  per scattare. Una sola frase educata all'inizio basterebbe.
- **Cosa va bene:** la Perla è muta e la riga la dice; «Ci ho lavorato N s» ha la descrizione (la prova la cerca); il
  contrasto di «Riprovo fra …» è il colore primario; le righe dei tasti sono `FlowRow`, quindi a 200 % vanno a capo.

### 7. Il tick per carattere riparte «a vuoto» se la chat si ricompone a metà risposta — non bloccante (bassa)
- **Dove:** `ReplyHaptics.kt:63-73` (`LaunchedEffect(answering, ticks, reducedMotion, lifecycle, haptics)`) e
  `ChatViewModel.kt:550` (`answeringText` è un flusso che emette subito il testo di adesso).
- **Cosa succede:** rotazione, ritorno dalle impostazioni, o una modifica all'interruttore a metà risposta riavviano
  l'effetto: il nuovo `ReplyTicker` vede tutto il testo come «nuovo» e suona fino a mezzo secondo di tick (al massimo ~6)
  mentre non arriva niente. Non rivibra la fine (quella è protetta), ma è una raffica senza cause.
- **Correzione:** al primo valore dopo l'avvio dell'effetto, dare il testo al ticker come già visto (come fa il tracker del
  ViewModel col primo stato).

### 8. Il nome «Riduci animazioni» nella riga delle impostazioni — non bloccante (da controllare sul Tab)
- **Dove:** `AssistantSettingsItems.kt:218` e il brief. Su One UI in italiano la voce potrebbe chiamarsi «Rimuovi
  animazioni» (non l'ho potuto controllare). Se il nome nella frase non è quello che la persona vede in
  Impostazioni › Accessibilità, la frase non aiuta. Controllare nel passo 4 e usare il nome vero.

### 9. Il ritmo dell'attesa (decisione per Alessio, non un errore) — nota
- Durante il riprovo (fino a 90 s) e le attese dell'engine (fino a 2 × 60 s) c'è un `WaitTick` al secondo, anche con
  «Vibrazione mentre scrive» spenta (DC-1b dice che gli altri tick restano). Fa fino a ~2 minuti di vibrazione a 1 Hz. È
  quello che dice il brief, ma conviene che Alessio lo senta nel passo 5 e decida se tenerlo.

### 10. Cose che ho guardato e vanno bene
- DC-1b: `Auto` + «Riduci animazioni» spegne i tick, `On` li riaccende, fine/errore/attese suonano sempre
  (`ReplyHaptics.kt:62-73`, prova `reducedMotionAutoKeepsOnlyMoments`).
- Il primo stato visto dal ViewModel non suona, e tornare dalle impostazioni non rivibra la fine (`ChatViewModel.kt:616-624`).
- Il riprovo parte solo senza azioni, una volta, con la chat in primo piano, e passa da `regenerate` con
  `strictToolExecution` (prova a leggere il sorgente: debole ma c'è).
- La notifica e la chat usano la stessa tabella (`AssistantNotifications.kt`), e la frase non contiene mai il testo del
  servizio.
- Il registro `AriaHaptics` si accende solo con `BuildConfig.TEST_VARIANT` e non scrive contenuto.
- Il tick per carattere non vibra con schermo spento, con la voce che legge, o a chat non `RESUMED`.

---

## B. Le prove: dove sono deboli

Ho cercato modifiche plausibili al codice che lasciano **tutte le prove verdi**. Ne ho trovate sei (le prime tre sono
quelle che chiedevi).

| # | Modifica plausibile | Perché le prove restano verdi | Cosa aggiungere |
|---|---|---|---|
| M1 | `ReplyTicker.MinGapMillis` da 84 a 100 o 120 ms (da 12 a 10 o 8 tick al secondo) | Le prove controllano solo il **tetto** (`<= 12` nella finestra, `>= 84` fra due tick). I minimi sono larghi: `ticks.size >= 40` in 5 s (`ReplyTickerTest.kt:46`) e `>= 12` in 2 s (`ReplyHapticsTest.kt:110`) | Un tetto **e un pavimento**: su 5 s di risposta a velocità Groq, almeno 55–60 tick e un intervallo medio ≤ 90 ms |
| M2 | In `ChatRoute.kt:413` mettere `cut = false` (o `true`) | `ChatBubblesTest` prova `MessageSlot` da solo con `cut` dato a mano; nessuna prova guarda cosa passa la pagina. `ChatPageTest` legge solo righe del sorgente e non cita `cut` | Una prova su `ChatRoute` vera (ViewModel finto, `ChatVmFixture`): «Rigenera» → mai le due risposte nello stesso fotogramma; ‹ › → crossfade (e la prima freccia dopo «Rigenera», rilievo 2) |
| M3 | In `ReplyHaptics.kt:68` mettere `immediate = false` con «Riduci animazioni» | `reducedMotionOnBringsTicksBack` controlla solo «ci sono tick» e «≤ 12 al secondo»: non dice quando partono | Con `reducedMotion` + `On`: il primo tick entro un fotogramma dal testo (non dopo 250 ms) |
| M4 | `repeatOnLifecycle(RESUMED)` → `STARTED` per gli eventi (`ReplyHaptics.kt:58`) | `stoppedChatPlaysNothing` usa `CREATED`, che li ferma comunque. Con `STARTED` una chat visibile ma non in primo piano (finestra non attiva, pannello sopra) vibrerebbe | Montare con `STARTED` e controllare che non suoni |
| M5 | `AriaMarkdown.OpenChipWindow` da 80 a 20 | Il marcatore delle prove (`[[segue:Fai qualcosa]]`) è lungo 22 caratteri; il caso «oltre la finestra» usa 200 | Un `[[segue:…` di 60 caratteri mentre arriva non deve mostrarsi (oggi con la finestra a 80 un marcatore più lungo di 80 **si vede** mentre arriva: `AriaMarkdown.kt:58` e la prova `answeringCutsOnlyTheOpenTail` lo fissa come voluto; con i suggerimenti della `.6b2` i marcatori `segue` saranno più lunghi) |
| M6 | Togliere `liveRegion` da `AnswerHeader.kt:151,159` o far annunciare i secondi | Nessuna prova guarda la semantica della riga di stato | Prova su `LiveRegionMode` del passo in corso e su cosa dice per `WaitingRateLimit` |
| M7 | Togliere il ciclo di scadenza in `ReplyTicker.poll` (`:66`), o portare `ExpireMillis` a 5000 | Il ciclo dopo (`:70`) toglie già tutti i dovuti passati: la scadenza non cambia nessun risultato. È codice morto, non un buco | Togliere il ciclo, o una prova che mostri quando serve (un orologio che salta oltre 40 ms) |

**Altre debolezze, già viste leggendo:**
- **`ChatPageTest` è quasi tutta lettura del sorgente** (`File(...).readText()` e `in`): `followBottomRunsOnTheScreenList`,
  `keyboardItemLastAndWithoutSemantics` («l'ultimo item» è solo «le due stringhe esistono dopo `FluidScreen(`»: si può
  spostare l'item in testa e la prova passa), `rootGlassKeepsItsThreeGuarantees`. Provano che il codice non è stato
  rinominato, non che funziona. Il report lo dice onestamente (§ 6.4); va bene per ora, ma il collaudo deve coprire quello
  che qui è solo testo (vedi § C).
- **`newChatHasBubblePearlAndNoOpenChip` e «la lista non salta (chiave `live`)»**: la seconda parte è solo la ricerca della
  stringa `item(key = "live")`. Il passaggio vero fra la bolla viva e il primo messaggio su disco (due elementi diversi:
  `LiveBubble` e `AssistantMessage`) non è provato: la domanda in vetro si ricostruisce, e con `sampleOnce` può lampeggiare.
- **`returningToTheChatDoesNotVibrate`** rimette lo **stesso** stato al flusso, che `distinctUntilChanged` butta via: la
  seconda metà non potrebbe fallire. La protezione vera è il primo controllo (`hapticsEmitted == 0` dopo la creazione), che
  invece vale.
- **`retriedAskKeepsStrictToolExecution`** legge il sorgente di `AssistantEngine.kt` e controlla che la stringa
  `strictToolExecution = true,` compaia nei 4.000 caratteri dopo `AskInput(`. Non prova che il riprovo la usi.
- **«Dalle app»** (`AssistChatAlignTest`): prova la funzione `assistChatEndEvent` e il testo, ma non che l'evento nasca solo
  al passaggio di `busy` da vero a falso (il `LaunchedEffect` non è provato).

---

## C. Il collaudo: i nove passi non bastano

I nove passi coprono bene la scena felice. Mancano le cose che le prove al PC **non** vedono e che toccano chi usa il Tab.
Proposte, in ordine di valore.

**Da aggiungere ai passi esistenti**
1. **Passo 2 (lungo):** aggiungere **la tastiera**. Né i nove passi né il report la collaudano (il report la lascia a «passi 1
   e 2», ma lì non c'è). Provare: tastiera che sale con composer a tre righe, a metà risposta che cresce (il seguito
   insegue? il fondo non salta?); tastiera che scende; tastiera mobile e tastiera fisica; contare le ricomposizioni (o
   `gfxinfo` durante l'animazione della tastiera) come chiede il § 9.1.6 del brief.
2. **Passo 2:** **la risposta di prima dopo la domanda dopo** (rilievo 2): invio di una seconda domanda con la prima risposta
   in vista: lampeggia? si chiude «Ci ho lavorato N s» se era aperto? la lista salta? E **la prima freccia ‹ ›** dopo una
   «Rigenera»: sfuma o scatta?
3. **Passo 2:** il **risalire anche di poco** durante la risposta (DC-1): il seguito si ferma e non torna giù da solo; poi
   «torna in fondo» riaggancia. È una decisione di Alessio e nei passi non c'è una riga per lei.
4. **Passo 3 (aptica):** nel registro contare anche l'**esito** di ogni `FrequentTick` (`Played`, `Merged`, `Dropped`): se
   molti sono `Merged`/`Dropped`, l'engine sta togliendo i tick che la chat crede di suonare e «12 al secondo» è solo sulla
   carta. Aggiungere: **rotazione e ritorno dalle impostazioni a metà risposta** (rilievo 7: raffica di tick a vuoto?) e
   l'ascolto soggettivo: i tick a 84 ms si sentono come un ritmo o come un ronzio? Alessio decide (DC-1).
5. **Passo 3:** con **l'aptica di sistema spenta**, il `dumpsys vibrator_manager` provato prima (come dice il brief) **e**
   con «Intensità vibrazione tocco» a zero su One UI: l'engine non legge `HAPTIC_FEEDBACK_ENABLED` di proposito, quindi
   su One UI il risultato non è prevedibile al PC.
6. **Passo 4:** annotare il **nome vero** della voce di One UI (rilievo 8), e controllare che il valore di
   `animator_duration_scale` vada davvero a 0.
7. **Passo 5 (limiti):** aggiungere **la rotazione durante il conto** (rilievo 1), **Home e ritorno** durante il conto, e
   **TalkBack acceso** durante `limite_breve` (rilievo 6: quanto parla?). Il dubbio 9.1 del report (copioni e due chiavi) va
   chiuso prima: il copione deve girare con una sola chiave.
8. **Passo 6 (errori):** oggi dice «copione `errore`» senza dire quale errore. Servono **tre copioni nuovi**: `chiave`
   (401, «ha rifiutato la chiave» col tasto), `rete` (o la modalità aereo: «Niente rete…» e «Riprova») e **«modello senza
   chiave»** (`NO_KEYS`, rilievo 5). Con due chiavi finte, anche il rimbalzo di «Usa …» (rilievo 4).
9. **Passo 8 («Dalle app»):** guardare **il momento in cui la risposta finisce**: durante lo scrivere c'è solo il testo,
   senza la domanda; a fine turno compare la bolla **sopra** e il testo scende (se la domanda arriva dal database a fine
   turno, ma non l'ho potuto verificare). Controllare anche che il colpo di fine suoni una volta e non al montaggio.

**Passi nuovi**
10. **Accessibilità** (un passo a sé): TalkBack sulla chat (domanda: cosa legge la bolla e che azioni offre; «Ci ho lavorato
    8 s»; la Perla non dev'essere letta; la riga «Riprovo fra…»); **testo al 200 %** e «Dimensione schermo» al massimo (righe
    dei tasti, barra con titolo piccolo, il chip del modello, il composer a tre righe); **tema scuro** con aurora al massimo
    (misurare il contrasto del testo sulla bolla di vetro: la tinta è al 78 %, `AriaUserBubble.kt:137`, e il testo è
    `onPrimaryContainer`; campionare i pixel da due schermate, non a occhio); aree di tocco ≥ 48 dp per la matita, le
    frecce, «Annulla», «Usa …».
11. **Rotazione e finestre:** verticale/orizzontale a metà risposta e con la tastiera aperta; schermo diviso (la chat non in
    primo piano: niente tick, niente eventi). Il report non ha mai provato il Tab in orizzontale.
12. **Chat nuova, prima domanda:** guardare il passaggio dalla bolla viva al primo messaggio su disco (la domanda in vetro
    si ricostruisce: lampo?), con e senza aurora.
13. **Misura del ritardo del testo:** un video a 60 fps basta per la soglia di 450 ms (16 ms di errore), ma serve un
    orologio nel video; oppure ricavarlo dal registro: ora di arrivo del pezzo (aggiungere al log di prova un tag con
    l'ora del pezzo) contro il primo fotogramma in cui il carattere si vede.
14. **Il consiglio del modello** (dubbio 9.2 del report): servono cinque risposte per vederlo; farne cinque col copione
    `testo` è dentro il collaudo, non dopo.

---

## D. Una riga per ogni punto che mi hai chiesto da utente

- **Domanda e risposta:** bolla di vetro 22/22/22/6, risposta senza card, Perla e «Ci ho lavorato N s». Coerente con DC-1.
  Rischi: contrasto sul vetro scuro, risposta di prima che si ricrea (rilievo 2).
- **«Rigenera»:** taglia come deciso (se la pagina passa `cut`, M2); la prima freccia dopo scatta (rilievo 2).
- **Chat nuova:** stessi pezzi delle salvate (bolla, Perla, taglio del `[[`); il passaggio al primo messaggio non è provato
  (§ B).
- **Chat lunga riaperta:** composer e lista nascosti finché non è in fondo (voluto, da guardare nel passo 1).
- **Limite breve / lungo / del giorno:** frasi chiare e in italiano (rilievo 5 per i ritocchi); i tasti giusti; il riprovo
  da solo non regge la rotazione (rilievo 1).
- **Modello senza chiave:** frase giusta, tasto assente (rilievo 5); nome umano senza catalogo e prezzo «Gratis» (rilievo 3).
- **Vibrazione accesa, spenta, in automatico:** come da DC-1b; raffica a vuoto al ricomporre (rilievo 7); 1 Hz nelle attese
  (rilievo 9).
- **«Dalle app» e la sua chat:** allineata; da guardare il passaggio a fine turno (§ C.9).
- **Tastiera e rotazione:** la strada è giusta sulla carta (ultimo item misurato, niente `imePadding` sulla schermata); ma
  non è mai stata provata né al PC né sul Tab (§ C.1, § C.11).

---

## E. Riepilogo

| # | Gravità | Cosa |
|---|---|---|
| 1 | non bloccante (alta) | La rotazione cancella il riprovo da solo e lo consuma |
| 2 | non bloccante | La prima freccia ‹ › dopo «Rigenera» scatta; la risposta di prima si ricrea alla domanda dopo |
| 3 | non bloccante (alta) | Modello senza dati: «Gratis, con un tetto al giorno» |
| 4 | non bloccante | «Usa ‹servizio›» rimbalza fra servizi già al limite; «Sono al limite X e Y» anche se non lo erano |
| 5 | non bloccante | Frasi dei limiti: «per un minuto … 75 s», secondi nudi, cifra ferma, «Annulla», `NO_KEYS` senza tasto |
| 6 | non bloccante | TalkBack: annuncio ogni secondo durante l'attesa (da provare); il riprovo non si annuncia |
| 7 | non bloccante (bassa) | Raffica di tick a vuoto quando la chat si ricompone a metà risposta |
| 8 | non bloccante | Nome della voce «Riduci animazioni» da verificare su One UI |
| 9 | nota | `WaitTick` a 1 Hz per fino a ~2 minuti: decide Alessio |
| P | prove | Sette modifiche che lasciano tutto verde (M1–M7); `ChatPageTest` quasi solo testo del sorgente |
| C | collaudo | Mancano: tastiera, rotazione, TalkBack, 200 %, scuro, risposta di prima, esito dei tick, 3 copioni d'errore |
