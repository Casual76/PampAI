# F6b1 · ramo `design/aria-minimale` · verifica 4 dei ritocchi grafici (giro 3)

## Verdetto: **UNISCE**

Nessun rilievo bloccante e nessuno da correggere. I rilievi nuovi sono quattro note.

- Intervallo: `git diff 713753e bee2881`, 8 commit, dal `22e804d` al `bee2881`.
- Lavoro di sola lettura: niente build, niente prove eseguite, niente dispositivo, niente rete.
- Le righe si riferiscono a `bee2881`.
- Percorso base: `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`.
- Le prove sono in `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/`.

**Invarianti: tutte rispettate.**

- `git diff --stat 713753e bee2881 -- engine core-assistant app` è vuoto.
- Nessun file `*.xml`, manifest, Gradle o schema è cambiato.
- `PAMPAI_DB_VERSION = 14` (`core-assistant/.../db/PampaiDatabase.kt:477`).
- Nessuna riga di codice del diff tocca `AskInput` o `strictToolExecution`. Il nome compare solo nel report.
- Il codice cambia solo in `PampaiRoot.kt` (lo spostamento di un commento), `chat/AssistantComposer.kt` e
  `chat/ChatComposer.kt`. L'overlay di sistema (`session/SessionBar.kt:64`) non passa `onPillsHeight` e resta com'era.

## Rilievi della verifica 3

| # | Rilievo | Stato | Commento |
|---|---|---|---|
| 1 | In orizzontale le prime righe del campo restano sotto il velo | **parziale**, il resto è dichiarato | `chat/ChatComposer.kt:286` e `:465-468`: le righe si contano da `topOverlayInset()`, cioè barra di stato + 46 + 64,4 dp (`engine/.../FluidScreen.kt:869-870`, `:2734-2736`). Il campo sta tutto sotto il velo quando c'è posto per una riga: tablet, finestre alte, la geometria delle prove. Sul telefono in orizzontale con la tastiera resta meno di una riga. Allora `coerceIn(1, …)` tiene una riga, e il campo resta sotto la coda del velo. Il § 18.7.5 lo dichiara con le misure, e le misure tornano: 142 − 134,4 = 7,6 dp. Per risolverlo serve l'engine (§ 18.7.6). |
| 2 | Le pillole non sono contate | **chiuso nel codice**, parziale sul telefono | `chat/AssistantComposer.kt:157-165`: `onSizeChanged` sta prima del `padding`, quindi la misura comprende gli 8 dp. L'`onDispose` rimette zero. `ChatComposer.kt:295`: le pillole si tolgono prima di contare. Non c'è un giro di ricomposizioni: il fondo del composer e la larghezza delle pillole non dipendono dalle righe. Sul telefono in orizzontale la pillola resta comunque nella parte densa del velo (§ 18.7.5). Sul lato destro vedi il rilievo nuovo 2. |
| 3 | Da una conversazione a una chat nuova il menu resta aperto | **chiuso** | `chat/ChatComposer.kt:514-526`: da un id a nessun id la chiave cresce. La prova la fissa sia sulla funzione sia a vista (`PlusMenuChatKeyTest`). Il limite dichiarato, da una chat nuova a una conversazione esistente, è reale. Il motivo scritto nel report però non regge del tutto: vedi il rilievo nuovo 1. |
| 4 | Il segno del «+» non segue l'inchiostro del suo vetro | **chiuso nel codice**, da vedere sul telefono | Vedi sotto, «Il segno del «+»». |
| 5 | Un'etichetta con l'accento arriva al modello | chiuso | La frase è corretta nel § 18.6.2, punto 5. |
| 6 | Le prove non misurano tutto | **chiuso**, con una riserva | Ci sono tutte le prove chieste: la rotazione seguita dal secondo piano o da Indietro, l'overlay col filtro spento, i 600 ms, la tastiera fisica, il doppio pannello, e il velo con una `FluidScreen` vera. La riserva è nel rilievo nuovo 3. |
| 7 | Il KDoc di `HistoryLayoutEffect` è staccato | chiuso | `PampaiRoot.kt:425`. |

### Il segno del «+»: da dove prende il colore

- Il contenuto del tasto (`chat/ChatComposer.kt:386-389`) si compone dentro `FluidGlassButtonInk(look, ink, ambientInk)`
  del **suo** `FluidGlassIconButtonCore` (`engine/.../FluidGlassControls.kt:1050-1052` e `:1132-1134`).
- `ink` è il `rememberGlassInk()` di quel tasto. Due casi:
  - il vetro non ha girato: il colore è `themeInk`, cioè il `LocalContentColor` che il tasto trova intorno. Nel modo in
    linea è quello del tema. È lo stesso del giro 2;
  - il vetro ha girato: il colore è `FluidGlassInkOnDark` o `FluidGlassInkOnLight` dello stato di quel vetro
    (`FluidGlassAdaptive.kt:1481-1486`).
  
  Nessun vetro più esterno entra.
- **D-A, l'inchiostro a zero.** In `GlassInkContent` l'alfa non sta nel colore. Va a parte, in `LocalGlassInkFade`
  (`FluidGlassAdaptive.kt:1496`, `:1510`). I colori dati sono pieni (`FluidGlassAdaptive.kt:406`, `:409`) e il contenuto
  si compone comunque. Quindi con `inkAlpha()` a zero il `SideEffect` gira ancora, e il segno, che sta fuori dal
  contenuto, resta visibile e del colore giusto. Il giro 2 aveva messo questo ripiego, e il giro 3 non lo rompe.
- Il colore arriva un fotogramma dopo, e prima della prima composizione c'è quello del tema. Il report lo dichiara.

### Un pannello solo: le strade controllate

- `chat/ChatComposer.kt:487-503`: «+» e anello usano la stessa funzione e lo stesso `Job` (`ContextRing(…,
  openWithRoom = openWithRoom)`).
- Un tocco nuovo annulla l'attesa. Fra `first { !it }` e `open()` non c'è un punto di sospensione, quindi nessuna corsa.
- Se la chat cambia mentre si aspetta, l'apertura in sospeso scrive nello stato della chat di prima:
  `remember(composer, chatKey)` e `remember(resetKey)` in `chat/ContextRing.kt:136`. Non si apre niente sulla chat
  nuova.
- Uscendo dalla composizione o ruotando, `rememberCoroutineScope` annulla l'attesa.
- Non ho trovato blocchi. L'unico caso stretto è nel rilievo nuovo 4.

### Il tablet e le altre finestre (la mia lettura)

- **Tablet in verticale, senza tastiera:** il fondo del composer è oltre 1.000 dp, il velo circa 134 dp: 4 righe.
- **Tablet in orizzontale con la tastiera** (800 dp, tastiera di circa 330 dp): (≈ 440 − 134 − 24) / 24 ≈ 11, quindi 4
  righe.
- **Telefono in verticale con la tastiera:** il fondo è intorno a 500 dp. Anche con due righe di pillole (circa 78 dp)
  le righe restano 4.
- **Nessuna regressione in verticale.** Prima il riferimento era 46 + 8 dp, ora circa 110-134 dp. La differenza conta
  solo quando lo spazio è poco, cioè in orizzontale.

---

## Rilievi nuovi

### 1. Il limite «da una chat nuova a una conversazione esistente» si potrebbe distinguere (**nota**)

- **Dove:**
  - `chat/ChatComposer.kt:514-526` (`ChatSwitch.keyFor`);
  - il report, § 18.7.2 punto 3 e § 18.7.5.
- **Cosa succede.**
  - Il report dice che per distinguere i due casi «da nessun id a un id» bisognerebbe sapere se l'id è nato da un invio,
    e che il composer non lo sa.
  - In realtà l'id di una chat nuova arriva solo dalla domanda che sta girando:
    `AssistantRuntime.setActiveConversation(id, surface, token)` → `track` (`core-assistant/.../runtime/AssistantRuntime.kt:398-405`).
  - Una notifica, invece, passa da `selectConversation` (`:381-386`), di solito con Aria ferma.
  - Il composer ha già due segnali: `preparingSend` (`ChatComposer.kt:308`) e `state.anyBusy` (`:239`). Con «da nessun
    id a un id» **e** Aria al lavoro si tratta della stessa chat. Negli altri casi si può chiudere.
- **Scenario.**
  1. Alessio è in una chat nuova e apre il «+».
  2. Tocca una notifica di PampAI che apre la conversazione 12, e l'attività resta la stessa.
  3. Il menu resta aperto sulla conversazione 12. «Nuova chat» e «Temporanea» ora si riferiscono a un'altra chat.
- **Correzione possibile.** Passare a `keyFor` anche `busy || preparingSend`, e trattare come stessa chat solo il
  primo id che arriva mentre Aria lavora. In alternativa basta correggere la frase del report: il limite è una scelta,
  non un'impossibilità.
- **Frequenza:** bassa. Il pannello è modale, e dall'interfaccia ci si arriva solo da fuori.
- **Sicurezza: media.** Ho letto la strada dell'id. Non ho escluso altre strade che diano un id senza un invio.

### 2. In orizzontale le pillole possono finire sotto i tasti di destra della barra (**nota**, da vedere sul telefono)

- **Dove:**
  - `chat/AssistantComposer.kt:157-170`: le pillole in una `FlowRow` da sinistra;
  - `chat/ChatRoute.kt:378-383`: il controllo del modello, `PinnedTrailing`, largo 108 o 156 dp;
  - `chat/ChatRoute.kt:398`: `fluidReadingWidth()`, cioè fino a 760 dp (`engine/.../FluidScreen.kt:823`).
- **Cosa succede.**
  - Il § 18.7.5 dice che la pillola sta accanto alla riga dei tasti ma non sotto i tasti, e cita il lato sinistro: il
    composer comincia a circa 90 dp, il tasto Indietro finisce a 62.
  - Sul telefono in orizzontale (circa 914 dp) il composer arriva però fino a circa 825 dp. Il controllo del modello
    comincia intorno a 740-790 dp.
  - La pillola va da circa 46 a 86 dp in altezza, quindi incrocia la riga dei tasti, che finisce a 70 dp.
  - La riga dei tasti prende i tocchi ed è disegnata sopra l'overlay.
- **Scenario.**
  1. Telefono in orizzontale, tastiera aperta.
  2. Alessio modifica una domanda e allega tre file con nomi lunghi.
  3. La terza pillola arriva sotto il selettore del modello.
  4. Il tocco sulla sua «×» apre il selettore invece di togliere l'allegato.
- **Correzione possibile.**
  - Al collaudo, guardare il caso con tre allegati.
  - Se succede, ci sono tre strade: limitare a destra la riga delle pillole quando sta sotto `topBarHeight()`; farla
    scorrere in orizzontale; oppure aspettare la richiesta all'engine del § 18.7.6.
- **Sicurezza: bassa.** Le larghezze vere delle pillole e la posizione del controllo non le ho misurate. Le ho ricavate
  dal codice.

### 3. Le prove: due cose che il verde non dimostra (**nota**)

- **Rotazione** (`chat/HistoryRetryTest.kt:238-275`).
  - Le due prove passano anche su `713753e`, e il report lo dice (§ 18.7.3).
  - Il report però non fa per loro un «rosso a mano». Per esempio: togliere `HistoryStopsRetry` dalla voce ripristinata,
    oppure la condizione `isChangingConfigurations`.
  - A leggerle, dovrebbero fallire, perché dopo la rotazione la Home non è composta e nient'altro ferma il conto. Però
    non è dimostrato.
- **Meno di una riga con la barra di stato.**
  - `ComposerUnderVeilTest` gira senza barra di stato (velo 110,4 dp), e a 440 dp c'è posto per una riga intera.
  - Il caso del telefono, con meno di una riga e il campo che resta sotto il velo, è coperto solo da tre punti:
    - la funzione pura (`ComposerLandscapeKeyboardTest`, «mai meno di una»);
    - la prova `ComposerPopoverTest` cambiata. Lì il campo va da circa 100 a 148 dp e il velo arriva a 110,4 dp: la prova
      ora accetta proprio questa situazione;
    - il § 18.7.5.
  - Va bene così, perché è un limite dichiarato. Va solo saputo: il verde di `ComposerUnderVeilTest` non vale per il
    telefono.
- **Segno del «+».** `PlusSignInkTest` passa dalla strada dello stile in evidenza, non dalla sonda che gira. Il codice
  legge `LocalContentColor` allo stesso modo per tutte e due le strade, quindi l'ipotesi è ragionevole. Il report lo
  dichiara.
- **Sicurezza: alta.** Ho letto le prove.

### 4. Un'attesa può restare orfana se cambia l'altezza della barra (**nota**)

- **Dove:** `chat/ChatComposer.kt:484` e `:487`, cioè `remember(keyboard, density, bar, scope)` con `var waiting` dentro.
- **Cosa succede.**
  - Se una chiave cambia durante i 600 ms, nasce una funzione nuova con `waiting = null`. L'attesa vecchia non viene
    annullata.
  - `density` e `scope` cambiano solo quando l'attività si ricrea, e allora lo scope annulla tutto.
  - `bar` è `topBarHeight()`, cioè la barra di stato più la fascia più 46 dp. Cambia solo se cambia l'inset della barra
    di stato.
- **Scenario** (raro).
  1. Il telefono è in orizzontale, e la barra di stato compare o sparisce mentre la tastiera scende.
  2. Alessio tocca il «+» e poi l'anello: si aprono tutti e due i pannelli, come prima del giro 3.
- **Correzione possibile.** Tenere il `Job` in un `remember {}` senza chiavi, fuori da quello della funzione. Oppure
  leggere `bar` con `rememberUpdatedState`.
- **Sicurezza: alta** sul codice. **Bassa** sulla possibilità che capiti.

---

## Cosa non ho potuto verificare

Servono il telefono o l'emulatore, esclusi da questo incarico:

- quanto si legge la riga del campo sotto la coda del velo, in orizzontale con la barra di stato (rilievo 1 della
  verifica 3, § 18.7.5);
- il colore del segno del «+» con una foto scura dietro, nei due temi, e la corsa vera del D-A;
- le pillole a destra sotto il selettore del modello (rilievo nuovo 2).
