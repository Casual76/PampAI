# F6b1 · ramo `design/aria-minimale` · verifica 2 dei ritocchi grafici (correzioni)

## Verdetto: **UNISCE**

Nessun rilievo bloccante. Consiglio di correggere i rilievi 1 e 2 prima del prossimo APK di prova. Gli altri sono note.

- Intervallo: `git diff 02f1e54 8101918` (`dcf13a9`, `104d094`, `6837729`, `1a0dafa`, `de7e9c6`, `8101918`).
- Lavoro di sola lettura. Niente build, niente prove eseguite, niente dispositivo, niente rete.
- Le righe si riferiscono a `8101918`. Percorso base: `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`.
- Le prove sono in `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/`.

**Invarianti.** Rispettate tutte:

- `git diff --stat` non tocca `core-assistant/`, `app/`, `engine/`, i file `*.xml`, gli schemi o Gradle.
- Room resta alla v14. Manifest e permessi sono invariati.
- Nessuna riga del diff tocca `AskInput` o `strictToolExecution`.

## Rilievi della verifica 1

### Lato chat (`F6b1-design-verifica1-chat.md`)

| # | Rilievo | Stato | Commento |
|---|---|---|---|
| 1 | «Conversazioni» sul telefono cancella il riprovo | **parziale** | Pausa e ripresa con Indietro funzionano. Anche «altra chat» e «Nuova chat» vanno bene: `open` e `newConversation` chiamano `cancel()` prima del `popBackStack`, e `resume()` dopo un `cancel()` non fa nulla. La pausa però resta appesa se l'app va in secondo piano dalla cronologia o se dalla cronologia si apre un'altra pagina. Vedi il rilievo nuovo 1. |
| 2 | Il pannello copre la bozza in orizzontale con la tastiera | **parziale** | Il pannello si appoggia sempre a `bar.top`, ma con meno di 56 dp di spazio copre ancora la barra. Il caso del verbale cade proprio lì. Vedi il rilievo nuovo 3. |
| 3 | Il pannello del contesto resta aperto quando cambia la chat | chiuso | `ContextRing.kt:134` usa `remember(resetKey)` e `ChatComposer.kt:247-248` dipende da `chatKey`. C'è un effetto collaterale: vedi il rilievo nuovo 4. |
| 4 | Le prove non misurano tutto | **parziale** | Ci sono prove nuove per il giro nelle impostazioni, l'altra chat e la tinta. Mancano ancora il tocco col dito che apre la riga delle azioni e il link o chip dentro la risposta che non deve aprirla. Vedi il rilievo nuovo 6. |
| 5 | Accessibilità del «+» | **parziale** | L'etichetta di chiusura e il Tab sono chiusi. L'ordine di lettura di TalkBack resta aperto, e il § 18.5 lo dichiara. |
| 6 | Comando del modello alto 46 dp | chiuso | `AssistantControls.kt:30-35` mette `requiredHeightIn(48.dp)` sul nodo che si tocca. Se un livello della barra ritaglia i 47 dp, il tocco nel dp esterno non arriva: va confermato sul telefono, come dice il § 18.5. |
| 7 | Due tocchi rapidi su Invio fermano la domanda | chiuso | Vedi il rilievo nuovo 5 per l'effetto collaterale. |
| 8 | Freccia «Conversazioni» e gesto Indietro in direzioni opposte | aperto | Nota di progetto, non trattata e non citata nel § 18. |
| 9 | La risposta intera è un solo nodo per TalkBack | aperto | Nota, non trattata e non citata nel § 18. |

### Lato impostazioni (`F6b1-design-verifica1-impostazioni.md`)

| # | Rilievo | Stato | Commento |
|---|---|---|---|
| 1 | La licenza di Lobe Icons non si vede | chiuso | `SettingsRoute.kt:135` chiama `fluidLicensesSection(licences = PampaiLicenses)`. La voce (`:237-243`) ha autore, MIT, URL e la frase sui marchi. Il testo intero resta in `assets/licenses/lobe-icons.txt`. |
| 2 | Loghi da 640 px | chiuso | Dettagli sotto la tabella. |
| 3 | «Solo modelli gratuiti» nel menu rapido | **parziale** | Il menu rapido e il catalogo completo aperti dalla barra della chat sono chiusi. Il catalogo completo aperto da Impostazioni → Modelli e quello dell'overlay mostrano ancora i modelli a pagamento. Vedi il rilievo nuovo 2. |
| 4 | Ricerca a parole libere | chiuso | `SettingsDirectory.kt:30-75`: parole vuote, radici, «basta una parola», ordine per parole trovate. Gli esempi del verbale («cambio modello», «dove metto la chiave», «modalità scura») portano alla voce giusta, e la prova li copre. |
| 5 | «Stato di Aria» senza il modello | chiuso | `SettingsRoute.kt:107` e `:231`. |
| 6 | La scelta cambia la chat aperta senza dirlo | chiuso | `ModelOverview.kt:85` e `:111`, `ExactModelPicker.kt:212`. |
| 7 | La famiglia del nome vince sul produttore | chiuso | Dettagli sotto la tabella. Resta, come dichiarato, il logo di OpenRouter sui modelli `openrouter/<nascosto>`. |
| 8 | Accessibilità del selettore | chiuso | Il comando è di 48 dp, «Selezionato» compare una volta e la riga ha `selected` e `Role.RadioButton`. Le righe degli strumenti del «+» sono scelte esclusive, quindi il ruolo va bene. Il contrasto sul vetro non si misura leggendo il codice. |
| 9 | Permesso del microfono dopo la rotazione | chiuso | `PermissionsSettings.kt:63` usa `rememberSaveable`. |
| 10 | Le prove non misurano tutto | **parziale** | Ci sono prove nuove per la licenza, `quickModels`, `RuntimePermissionRow` e il modello scelto che arriva nella domanda. `previousReplyBelongsToShownBranch` non costruisce ancora due rami. |

**Loghi (impostazioni, rilievo 2).**

- I 19 file sono WebP VP8L da 96 × 96 px con canale alfa, letti dall'intestazione.
- Ho confrontato ogni WebP con il PNG di `02f1e54` ridotto a 96 px con Lanczos e appoggiato su fondo bianco: differenza 0 su tutti. Il disegno quindi non cambia. Per Gemini cambiano solo i colori dei pixel del tutto trasparenti.
- Il disegno più grande è il marchio da 36 dp, con l'immagine al 74% (`AriaBrands.kt:102`, `ExactModelPicker.kt:341`), cioè 26,6 dp. Con densità 2,625 sono 70 px, e fino a densità 3,6 non c'è ingrandimento.
- `painterResource` decodifica ancora per ogni punto di chiamata, ma ogni immagine pesa circa 36 KB.

**Marchi (impostazioni, rilievo 7).** Ho controllato a mano questi casi, senza trovare regressioni:

- `openai/gpt-oss-*` (Groq), `meta-llama/llama-guard-*`, `qwen/qwq-32b` e `mistralai/devstral-*`;
- `microsoft/mai-ds-r1`, `perplexity/r1-1776` e `thudm/glm-4`;
- `groq/compound`, `openrouter/auto` e `models/gemini-*`.

---

## Rilievi nuovi

### 1. La pausa del riprovo resta appesa se l'app va in secondo piano dalla cronologia (**da correggere**)

- **Dove**:
  - `chat/ChatRoute.kt:143-153`: l'osservatore `ON_STOP` sta sul ciclo di vita della voce Home.
  - `chat/ChatRoute.kt:174`: `onChatVisible` parte con `repeatOnLifecycle(STARTED)`.
  - `PampaiRoot.kt:477`: `pausedBehind`.
  - `chat/ChatViewModel.kt:997-1010`: `onChatHidden` e `onChatVisible`.
  - `chat/AutoRetry.kt:143-156`: `hold` e `resume`.
- **Cosa succede.**
  - Aprendo «Conversazioni», la voce Home scende a `CREATED`. `ON_STOP` e l'uscita dalla composizione chiamano `onChatHidden(true)`, quindi `hold()`.
  - Se poi l'app va in secondo piano, a fermarsi è la voce History. La Home è già `CREATED`, non riceve un nuovo `ON_STOP`, e nessuno chiama `onChatHidden(false)`.
  - Il conto resta `held` finché il ViewModel vive. Tornando nell'app e premendo Indietro, `onChatVisible` lo riprende.
  - Lo stesso succede se dalla cronologia si apre un'altra pagina (Impostazioni, Consumi, Ricordi, «Dalle app»): il conto resta in pausa invece di fermarsi. Il § 18.2, punto 1, dice invece che «le altre pagine lo fermano come prima»: è vero solo partendo dalla Home.
- **Scenario.**
  1. Aria risponde con un limite. Sotto la risposta compare «Riprovo fra 40 s».
  2. Alessio apre «Conversazioni» sul telefono, preme Home e passa ad altro.
  3. Due ore dopo riapre PampAI: la cronologia è ancora davanti. Preme Indietro e dopo circa 40 s Aria rimanda da sola la domanda di due ore prima.
  4. Con lo stesso gesto dalla chat (Home → secondo piano), o col cassetto del tablet, il conto si ferma. La .6b1 (giro 1) fissa la regola «solo un'uscita vera lo ferma». Uscire dall'app è un'uscita vera.
- **Rotazione e ricreazione con la cronologia aperta.** Qui va bene. Con `isChangingConfigurations` il conto resta in pausa, la pila si ripristina e Indietro lo riprende. Se il sistema distrugge l'attività senza cambio di configurazione, il ViewModel muore e il conto con lui.
- **Correzione possibile.**
  - Nella rotta `History` di `PampaiRoot`, osservare il ciclo di vita della voce History, o quello dell'host: a `ON_STOP` senza `isChangingConfigurations`, chiamare `chat.onChatHidden(false)`.
  - In alternativa, in `ChatRoute`, ascoltare l'`ON_STOP` dell'attività oltre a quello della voce.
  - Per le altre pagine aperte dalla cronologia: chiamare `onChatHidden(false)` quando si naviga da History verso una rotta diversa da Home.
- **Prova mancante.** In `HistoryRetryTest`:
  1. Pila Home → Conversazioni.
  2. `rule.activityRule.scenario.moveToState(CREATED)`, poi `RESUMED`.
  3. Indietro.
  4. Il conto deve essere `null` e `submitted` vuoto.
  Serve anche un caso Conversazioni → Impostazioni → Indietro × 2.
- **Sicurezza: alta** sulla catena letta nel codice. **Media-alta** sul fatto che la voce Home non riceva un secondo `ON_STOP`. È il comportamento standard di `NavBackStackEntry`, che prende il minimo fra il proprio stato e quello dell'host, ma non l'ho eseguito.

### 2. «Solo modelli gratuiti» non vale per il catalogo completo aperto dalle impostazioni e dall'overlay (**da correggere**)

- **Dove**:
  - `chat/ExactModelPicker.kt:183-188`: il filtro c'è solo se `settings != null`.
  - `settings/ModelOverview.kt:81`: `ExactModelControl(...)` senza `settings`.
  - `session/SessionOverlay.kt:218`: `ExactModelControl(controller.modelSelection, conversationId)`, senza `settings` e senza cataloghi.
- **Cosa succede.** `8101918` filtra il catalogo completo solo dalla barra della chat (`ChatRoute.kt:386`). Il messaggio del commit e la frase del menu rapido parlano del catalogo completo in generale. `freeOnly` è acceso di serie (`AiModelStyle.kt:45`).
- **Scenario 1.**
  1. Nella chat il menu rapido mostra «Nessun modello gratuito… Puoi spegnerlo in Modelli».
  2. Alessio tocca la riga e arriva in Impostazioni → Modelli, tocca «Cambia modello» e lo stesso foglio ora elenca i modelli a pagamento, senza la nota «i modelli a pagamento non compaiono».
  3. Ne sceglie uno. La riga diventa «Solo gratuiti · non disponibile» (`ModelOverview.kt:25-30`).
  Lo stesso foglio ha quindi due contenuti diversi a seconda di dove lo si apre.
- **Scenario 2.**
  1. Nell'overlay di Aria, sopra un'altra app, il comando del modello apre il catalogo con i modelli a pagamento di OpenRouter.
  2. Alessio ne sceglie uno, e al primo invio `FreeOnlyGuard` lo rifiuta.
  È proprio lo scenario del rilievo 3 della verifica 1, su un'altra strada. Il blocco nel nucleo regge, quindi nessun costo e nessun rilievo bloccante.
- **Correzione possibile.**
  - In `ModelOverview` passare `settings = state.settings`.
  - Nell'overlay passare impostazioni e cataloghi del controller.
  - In alternativa, rendere `settings` obbligatorio.
- **Sicurezza: alta.**

### 3. Il pannello del «+» copre ancora la barra nel caso del verbale (**nota**)

- **Dove**:
  - `chat/ComposerPopover.kt:62-75`: `above = bar.top - gap` e `aboveSpace = above - safeTop`;
  - `chat/ComposerPopover.kt:89-92`: `coerceAtLeast(56.dp)`.
- **Cosa succede.**
  - Il pannello resta alto almeno 56 dp e si posa a `maxOf(safeTop, above - pane)`.
  - Copre la barra quando `bar.top < statusTop + 16 + 8 + 56 dp`, cioè quando il bordo della barra sta sotto circa `statusTop + 80 dp`.
  - Il verbale stima il bordo della barra a 60-90 dp. Con la barra di stato di circa 24 dp la soglia è circa 104 dp, quindi tutto quell'intervallo resta sotto.
  - Il § 18.5 dice che i 60-90 dp sono «sopra la soglia», ma confronta il bordo della barra con lo spazio sopra la barra.
- **Scenario.**
  1. S25 in orizzontale, circa 411 dp di altezza. Tastiera aperta di circa 200 dp, `maxLines = 4` (`ChatComposer.kt:336`), quattro righe di bozza.
  2. Il bordo alto della barra cade intorno a 80 dp, e `aboveSpace` vale circa 33 dp.
  3. Il pannello va da 40 a 96 dp, quindi copre circa 15 dp della barra: il margine alto e parte della prima riga.
  4. Si vede una riga di menu e mezza, che scorre.
  Va molto meglio di prima, che copriva circa tre righe.
- **Prova.**
  - `keyboardRaisedDraftStaysVisibleUnderShortenedPanel` alza la barra a 100 dp, in una finestra senza barra di stato (`safeTop` = 16 dp). Lo spazio sopra vale 76 dp e la soglia dei 56 dp non viene mai raggiunta.
  - `assertIsDisplayed` su «Quarta riga» (`ComposerPopoverTest.kt:269`) non accorge di un pannello sovrapposto, e controlla la riga più lontana dal pannello. Conta solo `panel.bottom <= bar.top + 1`.
- **Correzione possibile.**
  - Sotto i 56 dp, spostare la barra o il pannello verso il basso, sopra la tastiera.
  - Oppure aprire il foglio intero.
  - Oppure accettare il caso, ma dirlo giusto nel report.
- **Sicurezza: media.** Le misure della tastiera e della barra di stato sono stimate.

### 4. Il menu «+» e il pannello del contesto si chiudono da soli quando nasce la chat nuova (**nota**)

- **Dove**:
  - `chat/ChatComposer.kt:247-248`: `remember(composer, chatKey)` con `chatKey = state.conversation?.id`;
  - `chat/ContextRing.kt:134`.
- **Cosa succede.** In una chat nuova `conversation` è `null`. La conversazione nasce quando la prima domanda viene accettata, dopo la preparazione. A quel punto `chatKey` passa da `null` a un id e il menu si chiude.
- **Scenario.**
  1. Chat nuova. Alessio invia e, mentre si vede «Preparo la richiesta…», apre il «+» per preparare un allegato.
  2. Il menu si chiude da solo appena la conversazione esiste.
  La finestra di tempo è breve.
- **Correzione possibile.** Non chiudere quando la chiave passa da `null` alla prima chat, che è la stessa visita, oppure usare come chiave la generazione della bozza più l'id solo se non è nullo.
- **Sicurezza: media.** Non ho misurato quando `activeConversationId` diventa non nullo.

### 5. Lo Stop ignorato nei primi 400 ms non dà alcun segno (**nota**)

- **Dove**: `chat/AssistantComposer.kt:214-226`.
- **Cosa succede.** Non resta bloccato:
  - `uptimeMillis` è monotono;
  - il valore iniziale `Long.MIN_VALUE / 2` non va in overflow;
  - lo Stato si rilegge a ogni tocco.
  Lo Stop separato accanto all'invio in coda e quello della voce non passano dalla guardia.
- **Limite.** Chi tocca Stop entro 400 ms dall'invio, apposta, per un invio sbagliato, non ottiene nulla: nessuna vibrazione e nessun annuncio. La domanda parte e serve un secondo tocco. Il tocco su un tasto che «non risponde» è peggio di un tocco che risponde tardi.
- **Correzione possibile.** Una vibrazione o un annuncio di rifiuto, oppure 300 ms. Il valore resta da decidere al collaudo.
- **Sicurezza: alta** sul codice. L'effetto pratico dipende dalla durata reale di `preflight`.

### 6. Le prove nuove: cosa non misurano (**nota**)

- **Collegamento copiato.**
  - `HistoryRetryTest.kt:65` e `ChatPageTest.kt:432` scrivono di nuovo `pausedBehind = { … == Routes.History }` invece di usare il collegamento di `PampaiRoot.kt:477`.
  - Se si toglie la riga di `PampaiRoot`, tutte le prove restano verdi e il rilievo 1 della verifica 1 torna aperto.
- **«Nuova chat» dalla cronologia.** È montata in `HistoryRetryTest.mount()` ma nessuna prova la tocca. Anche il secondo piano dalla cronologia non è provato (rilievo nuovo 1).
- **Prove che passano anche sul codice di prima.** `anotherChatFromHistoryStopsIt`, `settingsStillStopIt` e `otherChatFromHistoryOpensItWithoutTheDraft` sono buone come guardia di non regressione, ma non mostrano la correzione. Il § 18.3 lo dice per le ultime due.
- **Soglia dello Stop.** In `quickSecondTapOnSendDoesNotStopTheQuestion` i primi due tocchi arrivano allo stesso `uptimeMillis`. La prova passerebbe con qualunque soglia positiva fino a 450 ms. Basta così, ma non misura i 400 ms.
- **Suite completa.** Non è stata rilanciata dopo `8101918`, che cambia codice di produzione (`ExactModelPicker.kt`). Sono state eseguite solo le prove mirate di `UiCorrectionsTest`. Ho cercato le altre prove che aprono il selettore con modelli OpenRouter: solo `ModelOverviewTest`, e `ModelOverview` non passa `settings`. Il rischio è basso. Va comunque rilanciata prima dell'APK.
- **Rimasti dalla verifica 1.**
  - Il tocco col dito che apre la riga delle azioni e il link o chip che non deve aprirla (chat, rilievo 4).
  - Un caso con due rami in `previousReplyBelongsToShownBranch` (impostazioni, rilievo 10).
- **Sicurezza: alta.** Ho letto le prove.

### 7. Il report § 18 non descrive più `8101918` (**nota**)

- **Dove**: `docs/piano-4.0/F6b1-report.md`, § 18.2 punto 10, § 18.3 e § 18.5.
- **Cosa non torna.**
  - Il report dice «Il foglio completo non è cambiato» e mette il foglio completo con «Solo gratuiti» fra i punti aperti. `8101918` invece lo filtra, ma solo dalla chat (rilievo nuovo 2).
  - La prova `noFreeModelOpensModelSettings` non è elencata, e il conteggio delle prove di `UiCorrectionsTest` (+2) è superato.
  - Il calcolo dello spazio minimo del pannello è sbagliato (rilievo nuovo 3).
  - Il punto 1 dice che le altre pagine fermano il conto, ma non quando si aprono dalla cronologia (rilievo nuovo 1).
- **Sicurezza: alta.**

---

## Cosa non ho potuto verificare

- Il tocco nel dp in più del comando del modello, se la barra dell'engine ritaglia.
- La tastiera vera in orizzontale.
- L'ordine di TalkBack.
- La resa dei loghi a 96 px sul telefono.

Servono il telefono o l'emulatore, esclusi da questo incarico.
