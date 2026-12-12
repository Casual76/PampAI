# F6b1 · ramo `design/aria-minimale` · verifica 3 dei ritocchi grafici (giro 2)

## Verdetto: **UNISCE**

Nessun rilievo bloccante.

I rilievi 1 e 2 riguardano la stessa cosa: il difetto D-B del collaudo è chiuso solo in parte. Consiglio di guardarli sul
telefono, in orizzontale con la tastiera, prima del prossimo APK di prova. Se lì il testo si legge, possono seguire su
`main`. Gli altri sono note.

- Intervallo: `git diff d093a8e 3e256eb`, cioè 12 commit, dal `9789d0b` al `3e256eb`.
- Lavoro di sola lettura: niente build, niente prove eseguite, niente dispositivo, niente rete.
- Le righe si riferiscono a `3e256eb`.
- Percorso base: `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`.
- Le prove sono in `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/`.

**Invarianti: tutte rispettate.**

- `git diff --stat d093a8e 3e256eb -- engine` è vuoto.
- Nessun file `*.xml`, manifest, Gradle o schema è cambiato.
- `PAMPAI_DB_VERSION = 14` (`core-assistant/.../db/PampaiDatabase.kt:477`).
- Nessuna riga del diff tocca `AskInput` o `strictToolExecution`.
- Non sono cambiati `PromptBuilder`, `PreRouter`, `CalcTools`, `PermissionGate`, i file `*Tools.kt` né le chiamate `Log.*`.
- In `core-assistant` c'è una sola riga di codice nuova (`ModelSelection.kt:65`). Gli altri cambi sono stringhe.

## Rilievi della verifica 2

| # | Rilievo | Stato | Commento |
|---|---|---|---|
| 1 | Il riprovo resta in pausa se dalla cronologia l'app va in secondo piano | chiuso | `PampaiRoot.kt:413-423`: a `ON_STOP` della voce History il conto si ferma, tranne con una rotazione e col ritorno alla chat. Vedi sotto per tutte le strade controllate. Una lacuna nelle prove è nel rilievo nuovo 6. |
| 2 | «Solo modelli gratuiti» manca nel catalogo di Impostazioni → Modelli e dell'overlay | chiuso | C'è una sola regola, `offeredModels` (`chat/ExactModelPicker.kt:400-404`), e `settings` è obbligatorio. Impostazioni → Modelli passa `state.settings`, l'overlay passa `SessionController.aiSettings` e `ModelSelection.catalogues`. In `core-assistant` la riga nuova espone un flusso che c'era già. |
| 3 | Il pannello del «+» copre la barra nel caso del verbale | chiuso, da vedere sul telefono | Con la tastiera aperta e meno di 240 dp di spazio, prima scende la tastiera e poi si apre il pannello. Il caso dei 56 dp minimi non capita più, salvo che la tastiera non scenda entro 600 ms. |
| 4 | Il menu «+» si chiude quando nasce la chat nuova | chiuso | `ChatSwitch` (`chat/ChatComposer.kt:484-497`). C'è un effetto collaterale: vedi il rilievo nuovo 3. |
| 5 | Lo Stop ignorato nei primi 400 ms non dà segno | chiuso | Al 45 % per 400 ms, senza vibrazione, come scelto nel § 18.6.6. Non resta mai chiaro: `waiting = guarded && action == Stop` (`chat/AssistantComposer.kt:296`). Se la risposta finisce prima, l'azione non è più Stop. `guarded` torna falso dopo `delay`. Se l'effetto si annulla, o riparte con un nuovo invio o lo stato sparisce col composer. |
| 6 | Le prove non misurano tutto | parziale | Chiusi: il collegamento copiato (le prove montano `chatPages`), «Nuova chat» toccata davvero, il secondo piano dalla cronologia, la suite rilanciata su `e24d534`. Restano aperti: la soglia di 400 ms non misurata, il tocco col dito sulla riga delle azioni, i due rami di `previousReplyBelongsToShownBranch`. |
| 7 | Il report § 18 non descrive `8101918` | chiuso | Il § 18.6 lo sostituisce. Due frasi del § 18.6 però non tornano col codice: vedi i rilievi nuovi 4 e 5. |
| — | Rimasti dalla verifica 1: freccia contro gesto Indietro, risposta letta come un blocco solo, ordine di TalkBack nel «+» | aperti per scelta | Il § 18.6 li dichiara. L'ordine di TalkBack è chiesto all'engine come P-74. |

**Riprovo dalla cronologia: le strade che ho controllato.**

| Strada | Esito |
|---|---|
| Indietro (tasto, gesto o freccia) | `popBackStack` rende `currentDestination` Home prima che la voce History si fermi, quindi niente stop. La Home torna `STARTED`, `onChatVisible` chiama `resume`. |
| Secondo piano, schermo spento, Recenti | `ON_STOP` di History con la destinazione History, quindi il conto si ferma. |
| Un'altra pagina aperta dalla cronologia | Il conto si ferma, sia da History sia dallo smontaggio della Home con `pausedBehind()` falso. |
| «Nuova chat» o un'altra conversazione | `newConversation` e `open` lo fermano. Poi `finish` toglie la pagina: Home è la destinazione, e l'osservatore non fa nulla. |
| Rotazione o tema con la cronologia aperta | Con `isChangingConfigurations` il conto resta in pausa. Nell'attività nuova l'osservatore si registra sulla voce History ripristinata: un secondo piano successivo lo ferma, Indietro lo riprende. Il manifest non dichiara `configChanges`. |
| Passaggio a una finestra larga con la cronologia aperta | `HistoryLayoutEffect` fa `popBackStack(Home)` e apre il cassetto, quindi il conto riparte. Era già così nel giro 1. |
| Processo ucciso | Il conto vive solo nel ViewModel (`AutoRetryClock`, niente `SavedStateHandle`), quindi non riparte. |
| Pagina «Conversazioni» lasciata aperta e visibile per ore | Il conto resta in pausa, e Indietro lo riprende con i secondi che restavano. È la regola scelta nella verifica 1 (la pagina fa come il cassetto), non un difetto del giro 2. |

## Difetti del collaudo sull'emulatore

| ID | Difetto | Stato | Commento |
|---|---|---|---|
| D-A | Il «+» senza segno né nome dopo una rotazione con la cronologia aperta | chiuso nel codice, da vedere sul telefono | Il nome sta sul nodo che si tocca. Il segno si disegna sopra il vetro (`chat/ChatComposer.kt:362-371`), quindi l'alfa dell'inchiostro del vetro non lo spegne più. Robolectric non riproduce la corsa (§ 18.6.3). Sul segno vedi il rilievo nuovo 4. |
| D-B | In orizzontale con la tastiera la bozza finisce sotto la barra, e il «+» diventa una striscia | **parziale** | Il pannello ora si apre intero dopo che la tastiera è scesa. Il campo si ferma alla riga dei tasti, ma il velo arriva più in basso e le pillole sopra il campo non sono contate: rilievi nuovi 1 e 2. |
| D-C | «cambio modello» non trova niente | chiuso (giro 1) | «cambio» è fra le parole ignorate (`settings/SettingsDirectory.kt:50`). |
| D-D | Il conto del riprovo sparisce dopo la cronologia | chiuso | Pausa e ripresa (giro 1), più lo stop in secondo piano (giro 2). |
| D-E | Apostrofi al posto degli accenti | chiuso per l'app | I tre casi della cattura sono corretti. In `feature-assistant` non ho trovato frasi visibili con l'apostrofo. In `core-assistant` restano testi per il modello, registri e messaggi di eccezione. Le frasi dell'engine sono elencate nel § 18.6.5. Un'etichetta cambiata finisce però anche al modello: rilievo nuovo 5. |
| D-F | Il «+» non dice aperto o chiuso; il modello è letto due volte | chiuso | Il nome «Chiudi il menu…» è del giro 1. `clearAndSetSemantics` ha una sola descrizione, il ruolo e il tocco (`chat/AssistantControls.kt:50-54`). Il primo modificatore è `fluidPressable`, ma l'`onClick` esplicito tiene l'azione comunque. |
| N-1 | Il primo fuoco di TalkBack prende tutta la fascia in alto | aperto | È dell'engine, e non è trattato. |
| N-2, N-3, N-5, N-7, N-8, N-9 | Campi delle chiavi grigi, testo sfocato dietro la dettatura, strisce rosse nel tema scuro, menu che coprono il proprio tasto, cronologia vuota in orizzontale, icone delle azioni chiare | aperti | Note non trattate in questo giro e non citate nel § 18.6. |
| N-4 | «trascrizione» non trova Voce e assistente | aperto | `settings/SettingsDirectory.kt:132-134` mette «trascrizione» solo in Modelli predefiniti e Ordine dei servizi. |
| N-6 | «Consenti» non sembra un tasto | chiuso | Sta nel `badge` a destra della riga, col colore d'accento e in seminegrassetto (`settings/PermissionsSettings.kt:86`, `:100-109`). «Gestisci» resta grigio. |
| N-10 | Testo al 200 %: suggerimenti attaccati ai bordi e «Cerca nelle impostazi…» | chiuso, da vedere sul telefono | L'altezza minima del suggerimento segue la riga più 20 dp (`chat/ChatMessages.kt:136-141`). Dal 130 % il segnaposto è «Cerca». La prova usa il 200 % lineare di Robolectric. |
| N-11 | ANR al primo avvio | ambiente | — |

---

## Rilievi nuovi

### 1. In orizzontale con la tastiera le prime righe del campo restano sotto il velo della barra (**da correggere**, da vedere sul telefono)

- **Dove**:
  - `chat/ChatComposer.kt:276-289`: il riferimento è `FluidScreenDefaults.topBarHeight()` più 8 dp;
  - `chat/ChatComposer.kt:443-446`: `fieldLinesUnderBar`;
  - `chat/ChatRoute.kt:388-401`: il composer sta nell'`overlay` di `FluidScreen`.
- **Cosa succede.**
  - `topBarHeight()` è la barra di stato più la riga dei tasti, cioè 46 dp (`engine/.../FluidScreen.kt:847-848`).
  - Il velo, «la sfumatura bianca» del collaudo, arriva circa 61,6 dp più in basso (`FluidScreen.kt:851-853`).
  - L'overlay si disegna **sotto** la barra e sotto il velo (`FluidScreen.kt:856-857`).
  - Il campo quindi non passa più sopra la riga dei tasti, ma la sua parte alta resta sotto il velo. D-B diceva proprio che lì il testo non si legge.
  - Il § 18.6.2 al punto 3 lo sa («col velo, non starebbe nessuna riga»), ma il § 18.6.6 non lo mette fra i punti aperti.
- **Scenario.** È la geometria della prova `longDraftStaysUnderTheBar`: 400 dp di altezza, tastiera di 250 dp, nessuna barra di stato.
  1. Il fondo del composer è a 142 dp. La riga dei tasti finisce a 46 dp, il velo a circa 108 dp.
  2. `fieldLinesUnderBar` dà 2 righe: il campo va da 70 a 142 dp.
  3. La prima riga di testo, circa da 82 a 106 dp, sta tutta sotto il velo. La seconda è quasi libera.
  4. Se sul telefono resta meno spazio (il collaudo diceva «si vede solo il bordo inferiore»), il campo scende a una riga sola, e anche quella può cadere sotto il velo.
- **Prova.** `ComposerTestHost` (`ComposerTestHost.kt:51-79`) non monta `FluidScreen`: niente barra e niente velo. La prova confronta solo con `topBarHeight()`. Il verde quindi non dice nulla sulla leggibilità.
- **Correzione possibile.**
  - Misurare dal fondo del velo, almeno in parte (`topOverlayInset()`), e accettare una riga.
  - Oppure togliere il velo sopra il composer quando la tastiera è aperta. È una richiesta all'engine.
  - Oppure confermare sul telefono che la riga che si scrive, l'ultima, resta leggibile, e scriverlo nel report.
- **Sicurezza: media.** Le misure del velo e dell'overlay vengono dall'engine e sono sicure. Quanto il velo copra davvero il testo dipende dalla sfumatura e dall'altezza vera della tastiera, che non ho visto.

### 2. Le pillole sopra il campo non sono contate e in orizzontale finiscono sotto la barra (**da correggere**)

- **Dove**:
  - `chat/AssistantComposer.kt:151-160`: le pillole (`FlowRow` con «Preparo la richiesta…», «Modifico il messaggio», allegati, strumento scelto, «Aggiungi una chiave») stanno **sopra** il campo, nella stessa colonna;
  - `chat/ChatComposer.kt:280-286`: `fieldLinesUnderBar` mette la cima del campo a ridosso della barra e non toglie l'altezza delle pillole.
- **Cosa succede.** Il campo può arrivare a `barra + 8 dp`, e le pillole, alte circa 32 dp più 8 dp, salgono oltre, sotto la riga dei tasti della barra.
- **Scenario.**
  1. Alessio modifica una sua domanda lunga in orizzontale, con la tastiera aperta.
  2. Stessa geometria del rilievo 1: il campo va da 70 a 142 dp. La pillola «Modifico il messaggio», l'unico modo di annullare la modifica, va da circa 30 a 62 dp: sotto i tasti della barra e il loro velo.
  3. Lo stesso vale con un allegato: la «×» per toglierlo non si vede.
  Prima del giro 2 succedeva lo stesso, con il campo ancora più alto.
- **Correzione possibile.** Passare a `fieldLinesUnderBar` la cima della colonna del composer, non il fondo meno il campo. Oppure misurare le pillole e toglierle dallo spazio. Nella prova serve una pillola.
- **Sicurezza: alta** sul codice. **Media** su quanto spesso capiti.

### 3. Passando da una conversazione a una chat nuova il menu «+» resta aperto (**nota**)

- **Dove**:
  - `chat/ChatComposer.kt:484-497`: un id nullo azzera `last`, quindi da `8` a `null` la chiave non cambia, e nemmeno da `null` a `9`;
  - la prova lo fissa così: `PlusMenuChatKeyTest.kt:38`.
- **Cosa succede.** La verifica 1 (chat, rilievo 3) chiedeva che menu e pannello si chiudessero cambiando chat. Ora si chiudono solo fra due id. Da una conversazione esistente a una chat nuova il menu resta, e resta anche se poi si arriva a un'altra conversazione passando da una chat nuova.
- **Scenario.**
  1. Nella chat 8, Alessio apre il «+».
  2. Senza che il composer esca dalla composizione, una richiesta da fuori porta la Home su una chat nuova.
  3. Il menu resta aperto sulla chat nuova.
  Dall'interfaccia è difficile arrivarci, perché il pannello è modale e un tocco fuori lo chiude prima.
- **Correzione possibile.** Ricordare l'id della chat in cui il menu è stato aperto, e trattare come «stessa chat» solo il passaggio da `null` al primo id **durante un invio**. Oppure chiudere da un id a `null`.
- **Sicurezza: alta** sul codice. **Bassa** sulla frequenza.

### 4. Il segno del «+» non segue più l'inchiostro del suo vetro, e il § 18.6 lo spiega con un annidamento che il codice non mostra (**nota**)

- **Dove**:
  - `chat/ChatComposer.kt:319`: `inlineField = true` sempre;
  - `chat/AssistantComposer.kt:272`: in quel modo `leading` riceve `backdrop`, la pila della pagina, non `controlBackdrop`. Il «+» sta **accanto** alla capsula, non sopra;
  - `chat/ChatComposer.kt:370-371`: il segno non ha `tint`, quindi prende `LocalContentColor`. Nell'overlay della chat è quello dato da `PampaiTheme` (`onBackground`, `theme/PampaiTheme.kt:40`), se in mezzo nessuno lo cambia.
- **Cosa succede.**
  - Il § 18.6.2 al punto 4 dice che il «+» «sta sulla capsula del composer e campiona il materiale che lei pubblica», e che il segno «usa l'inchiostro della capsula». Nel modo in linea, l'unico usato dalla chat, il «+» campiona la pila della pagina.
  - Se il suo vetro è adattivo, prima il segno stava in `GlassInkContent` e passava al chiaro o allo scuro secondo cosa c'era dietro (`FluidGlassAdaptive.kt:1477-1486`). Ora resta del colore del tema.
- **Scenario.**
  1. Tema chiaro. Scorrendo, una foto scura o un blocco di codice scuro passa dietro il «+».
  2. Se il vetro del tasto si scurisce, il segno resta scuro su scuro.
  3. In tema scuro succede il contrario, con contenuto chiaro dietro.
  Si aggiunge la differenza già dichiarata: premendo, il vetro cresce e il segno no.
- **Correzione possibile.** Al collaudo guardare il «+» con una foto dietro, nei due temi. Se il vetro gira, dare al segno il colore che il vetro espone (`LocalFluidGlassAppearance`), o aspettare il rimedio dell'engine (§ 18.6.5) e rimettere il segno nel contenuto. Correggere anche la frase del report.
- **Sicurezza: media** sul fatto che il «+» non stia sulla capsula. **Bassa** sull'effetto visibile: non ho verificato che il vetro di quel tasto sia adattivo né quanto cambi.

### 5. Un'etichetta con l'accento nuovo arriva anche al modello (**nota**)

- **Dove**: `core-assistant/.../reminders/Reminders.kt:50` (`WEEKDAYS("dal lunedì al venerdì")`) è letta da `tools/device/ReminderTools.kt:46` (`line("ripeti", repeat.label)`) e `:65`, cioè dal risultato di `promemoria_crea` e `promemoria_elenco` per il modello.
- **Cosa succede.** Il § 18.6.2 al punto 5 e il commit `9789d0b` dicono che i risultati degli strumenti per il modello restano com'erano. Questo cambia. È innocuo: è UTF-8, il modello lo legge, e nessuna prova confronta la frase vecchia (ho cercato «lunedi'» nelle prove). La stessa etichetta si vede in `memory/RemindersRoute.kt:104`, quindi l'accento lì è giusto.
- **Correzione possibile.** Nessuna nel codice. Basta correggere la frase del report.
- **Sicurezza: alta.**

### 6. Le prove nuove: cosa non misurano (**nota**)

- **Rotazione e poi secondo piano.** `rotationOnHistoryKeepsTheHold` (`HistoryRetryTest.kt:211-219`) controlla solo che dopo `recreate()` restino 70 s. Dopo la ricreazione l'albero Compose non c'è più. Non prova quindi due cose:
  - che l'osservatore si registri sulla voce History dell'attività nuova, che è quello che ferma il conto se poi l'app va in secondo piano;
  - che Indietro, dopo la rotazione, riprenda il conto.
  La strada `PlusAfterRotationTest` (contenuto rimesso e `restoreState`) mostra come farlo.
- **Overlay con il filtro spento.** `overlayCatalogueHidesPaidModels` usa il filtro acceso, ma `SessionController.aiSettings` parte già da `AiSettings()`, che ha il filtro acceso di serie (`SessionController.kt:76-78`, `AiModelStyle.kt:45`). La prova passerebbe anche se le impostazioni vere non arrivassero mai. Manca il caso inverso: col filtro spento, nell'overlay il modello a pagamento deve comparire.
- **Orizzontale.** `ComposerTestHost` non ha la barra né il velo né le pillole (rilievi 1 e 2). `FakeKeyboard` scende sempre: la strada dei 600 ms, con la tastiera che non scende, e la tastiera fisica (`isImeVisible` falso) non sono provate. A leggerle, la prima apre comunque il pannello stretto, la seconda lo apre subito.
- **Doppio pannello.** Nei 600 ms di attesa nessun pannello modale è ancora aperto: un tocco sul «+» e poi sull'anello apre tutti e due quando la tastiera scende. È un caso raro e senza prova.
- **Sicurezza: alta.** Ho letto le prove.

### 7. Il commento di `HistoryLayoutEffect` è rimasto staccato (**nota**)

- **Dove**: `PampaiRoot.kt:373`. Il KDoc «Al cambio di larghezza la cronologia aperta cambia forma…» sta ora sopra il KDoc di `chatPages`. `HistoryLayoutEffect` (`:427`) è rimasto senza documentazione.
- **Correzione possibile.** Spostare la riga sopra `HistoryLayoutEffect`.
- **Sicurezza: alta.**

---

## Orizzontale con la tastiera: le domande del brief

Le risposte vengono dalla lettura di `rememberOpenWithRoom` (`chat/ChatComposer.kt:455-475`) e di `fieldLinesUnderBar`.

- **Tablet in orizzontale** (circa 800 dp di altezza, tastiera di circa 330 dp):
  - la cima del composer è intorno a 400 dp, quindi c'è spazio per più di 240 dp e il pannello si apre subito, nei circa 310 dp che ha;
  - il campo ha 4 righe.
- **Finestra divisa.**
  - Se la tastiera copre la nostra metà, lo spazio scende sotto i 240 dp: prima scende la tastiera, poi si apre il pannello. Va bene.
  - Se la tastiera sta nell'altra metà, gli inset dell'IME sono a zero e il composer non sale. Con circa 280 dp di spazio il pannello si apre subito. Se in quel caso `isImeVisible` sia vero non l'ho verificato, ma l'esito non cambia.
- **Tastiera fisica.** `isImeVisible` è falso, quindi il pannello si apre subito e il campo ha 4 righe.
- **Tastiera che non scende.** Dopo 600 ms il pannello si apre comunque nello spazio che c'è: torna la striscia della cattura 57, ma senza blocchi né cicli. Due tocchi sul «+» durante l'attesa aprono una volta sola.

## Cosa non ho potuto verificare

Servono il telefono o l'emulatore, esclusi da questo incarico:

- la leggibilità sotto il velo in orizzontale (rilievo 1);
- il colore del segno del «+» con una foto dietro (rilievo 4);
- la corsa vera del D-A;
- il testo al 200 % non lineare di Android 14.
