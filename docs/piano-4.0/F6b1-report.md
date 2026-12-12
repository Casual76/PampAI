# Rapporto F12.pampai.6b1 — La pagina, la risposta e l'aptica

- **Ramo:** `f12/6b1-pagina-risposta-aptica` (da `origin/main` @ `43de632`, sopra la base del brief `9e7f6f1`: solo
  documenti in mezzo). Push sul ramo dopo ogni tappa (eccezione voluta del § 12); **niente unione su `main`**.
- **Worktree:** `/home/builder/worktrees/pampai-f12-6a` (VM Cloud), ramo nuovo; nessun worktree in piu'.
- **Engine:** `engine/` a `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981` (R36), **non modificato**; `engine.properties`
  invariato.
- **Room:** **invariato a v14** (`7.json..14.json` intatti; una query nuova in `MessageDao`, nessuna tabella o colonna). Una
  chiave nuova nel DataStore `pampai`: `typing_haptics`.
- **Invariati:** `docs/piano-4.0/piano.md`, `STATO.md`, i permessi dei manifest. `VIBRATE` arriva gia' con `engine-ui`
  (`engine/engine-ui/src/main/AndroidManifest.xml:11`, ricordato in `app/src/main/AndroidManifest.xml:4`): nessun
  `uses-permission` nuovo nel diff.
- **Tutte e sette le tappe del codice sono consegnate** (1–6); la tappa 7, il collaudo, la organizza l'orchestratore: nel
  ramo c'e' tutto quello che serve (§ 6). Nessun taglio verso una `.6b1-bis`.

## 0. I commit

| Tappa | Commit | Cosa |
|---|---|---|
| 1 | `1474f58` | gli errori a parole: `AriaFailures`, notifica, riprovo da solo, copioni |
| 2 | `1d9c6ee` | l'aptica: `ReplyTicker`, `ReplyHaptics`, tracker nel ViewModel, DC-1b, registro `AriaHaptics` |
| 3 | `ac7e627` | le bolle, il testo che arriva e lo stato (anche la chat nuova), il taglio di «Rigenera» |
| 3 (corr.) | `0ca4bbf` | il taglio senza fotogrammi doppi (`MessageSlot` con la chiave, non `AnimatedContent`) |
| 4 | `6f86c90` | la chat su `FluidScreen`, la radice dei vetri, `ChatTopBar` tolto |
| 5 | `935caeb` | il modello in parole e il consiglio |
| 6 | `84765d7` | «Dalle app» allineata |
| report | (questo) | `docs/piano-4.0/F6b1-report.md` |

---

## 1. Tappa 1 — Gli errori dei piani gratuiti, a parole (§ 6)

- **`AriaFailures`** (`core-assistant/.../chat/AriaFailures.kt:67`), Kotlin puro: `classify(kind, retryAfterSec, provider,
  httpCode, providerMessage, freeModelCap)` (`:82`), piu' le forme per lo stato vivo (`:100`), per un `AiError` (`:108`) e
  per una risposta salvata col suo `FailureDetail` (`:122`). I casi (`AriaFailureCase`): `LIMIT_SHORT`, `LIMIT_DAY`,
  `LIMIT_UNKNOWN`, `KEY_REFUSED`, `OFFLINE`, `OTHER`. La regola (`limitCase`, `:177`): prima `freeModelCap` (giorno), poi
  **Gemini sempre «tipo non noto»** (il `quotaId` non arriva, P-62), poi le parole del giorno (`free-models-per-day`, «per
  day», `RPD`, `TPD`, `daily`), poi oltre 15 minuti = giorno, poi le parole del minuto (`free-models-per-min`, «per
  minute», `RPM`, `TPM`), altrimenti tipo non noto. Per una risposta salvata l'attesa si rilegge dal messaggio («try
  again in 7m12s», con la regola dell'engine) **solo per scegliere il caso**: nella frase non si ridice un'attesa vecchia.
- **Le frasi** (`text`, `:134`), una tabella sola (frasi aggiornate ai giri 1 e 2, § 11 e § 12): «Groq ha raggiunto il
  limite al minuto. Puoi riprovare fra 1 min 15 s.» (nella chat senza il numero); «Hai finito le domande gratuite di oggi
  con Groq. Tornano fra circa 7 min. Puoi aspettare, o aggiungere la chiave di un altro servizio.» (senza attesa: «Tornano
  più tardi, di solito domani.»); «Gemini ha raggiunto il limite. Puoi riprovare fra 40 s.» / «… più tardi.»; «Groq ha rifiutato la chiave: forse è scaduta o è
  stata tolta.»; «Niente rete: controlla la connessione. La domanda resta qui.»; gli altri `FailureKind` con le frasi di
  prima, ripulite; con due o piu' servizi al limite «Groq e Gemini hanno raggiunto il limite.». **Nessuna frase contiene il
  testo del servizio.** `AssistantTexts.failure` (`feature-assistant/.../chat/AssistantTexts.kt`) e
  `AssistantNotifications.failureText`/`resultFailureText` passano tutti da qui: le due copie di prima sono sparite.
- **La notifica** (`core-assistant/.../service/AssistantNotifications.kt`): `ExecutionResult`
  (`core-assistant/.../runtime/AssistantEngine.kt`) porta anche `provider`, `retryAfterSec`, `freeModelCap` e `failureCase`
  (il caso lo sceglie il motore dove c'e' ancora l'errore; mai il messaggio), e `ariaFailure()`; il titolo resta «Aria ha
  risposto» / «Aria si è fermata».
- **I tasti** (`FailureActionRow`, `ChatMessages.kt:415`): «Usa ‹servizio›» per il limite del giorno e per quello di tipo
  non noto (`alternativeProvider`, `FailureActions.kt`: un servizio verificato, diverso da chi ha fallito e da chi la
  domanda ha gia' provato; con «Solo modelli gratuiti» solo se ha un modello gratuito, `AiFreeOnly.limit`), che fa
  `onRegenerateWith`; «Apri le chiavi» per il giorno e la chiave rifiutata (`openSettingsSection("chiavi")`).
- **Il riprovo da solo** (`AutoRetry.kt`; nel `ChatViewModel` `considerAutoRetry`, `ChatViewModel.kt:499`):
  `AutoRetryPolicy.delaySec` (`AutoRetry.kt:42`) riprova **solo** il limite breve o di tipo non noto, con l'attesa detta dal
  servizio, se e' **fra 61 e 90 s** o **fino a 90 s dopo le due attese dell'engine** (`LiveQuestionFacts` le conta dagli
  stati `WaitingRateLimit`); mai dopo un'azione (una ricevuta, uno strumento che scrive, una conferma chiesta), mai con
  la chat dietro o l'app in secondo piano, una volta per domanda. Il primo stato visto quando il ViewModel nasce non fa
  partire niente. Sotto la risposta «Riprovo fra 75 s» che conta, con **Annulla**; a zero la stessa strada di «Riprova»
  (`regenerate`, quindi l'`AskInput` del motore con `strictToolExecution = true`). Annulla, una domanda nuova, l'uscita
  dalla chat, un'altra conversazione o un tocco su «Riprova» fermano il conto. Ogni secondo un `WaitTick` (tappa 2).
- **I copioni** (`app/src/diProva/.../prova/ScriptedProvider.kt`, `CopioneAi.kt`): `lungo`, `limite_breve`, `limite`,
  `limite_giorno`, col contatore delle chiamate nel `CopioneState` azzerato a ogni cambio di copione (§ 6.1). I 429 passano
  da `AiErrorMapper.map`, come al telefono.
- **Lo slot delle azioni della risposta** e' una riga nell'engine: card delle ricevute, card della memoria, tasti
  dell'errore e riga delle azioni ora stanno in una colonna (in una riga il primo pezzo a tutta larghezza lasciava zero
  spazio agli altri).

## 2. Tappa 2 — L'aptica della risposta (§ 7, DC-1, DC-1b)

- **`ReplyTicker`** (`chat/ReplyTicker.kt`), puro con l'orologio passato: conta i code point visibili nuovi (gli spazi no,
  un accento staccato fa parte della lettera); ogni carattere e' dovuto dopo 250 ms (il ritardo di `AriaArrival`, dalla
  costante di `AriaMarkdown`), sparso come l'engine (16 ms per carattere, stretti nei 200 ms); al piu' **uno ogni 84 ms**
  (12 in ogni secondo); i dovuti in piu' si perdono (un dovuto che non trova posto entro 40 ms sparisce), quindi i tick
  si fermano entro mezzo secondo dall'ultimo pezzo. Con il testo intero (`immediate`) niente ritardo.
- **`ReplyHaptics`** (`chat/ReplyHaptics.kt:44`), montato in `ChatRoute`: gli eventi del ViewModel solo con la chat
  `RESUMED` (`repeatOnLifecycle`), anche con «Riduci animazioni»; il tick per carattere (`runReplyTicks`, `:80`: una
  coroutine che dorme fino al prossimo tick o a un pezzo nuovo, mai un ciclo di fotogrammi) solo con l'interruttore, la
  chat `RESUMED`, lo schermo acceso (`PowerManager.isInteractive` al tick) e Aria che non legge ad alta voce. Tutto passa
  da `rememberFluidHaptics()`. Risparmio energetico e aptica di sistema li decide l'engine.
- **Il tracker nel `ChatViewModel`** (`ChatViewModel.kt:534`): `FluidAssistantHapticTracker` riceve gli stati del runtime
  della chat aperta; **il primo stato visto non suona**, poi solo gli stati che cambiano davvero; gli eventi escono da
  `hapticEvents` (`:538`), un flusso senza memoria (chi non ascolta li perde). Tornare dalle impostazioni, ruotare o
  ricreare il ViewModel non rivibra. `ActionConfirmed`/`Reject` al «Sì»/«No» del foglio (`resolve`, `:828`); una ricevuta
  nuova di una scrittura riuscita (`ToolReceipt.isWrite`, nuovo, e `COMPLETED`/`ACCEPTED`) sulla risposta viva suona
  `ActionConfirmed` una volta per azione, salvo se il «Sì» l'ha gia' suonato (giro 2: contano solo le ricevute chiuse, § 12). Le attese (dell'engine e del
  riprovo da solo) danno un `WaitTick` quando cominciano e uno quando Aria riprova, mai uno al secondo (decisione del 10/12).
- **DC-1b**: `TypingHaptics` (`Auto`/`On`/`Off`, chiave `typing_haptics`, assente = `Auto`) in `PampaiSettingsStore`;
  `allowsTicks(reducedMotion)`. La riga «Vibrazione mentre scrive» in Impostazioni › **Voce e assistente**
  (`AssistantSettingsItems.kt`, `TypingHapticsRow`): mostra lo stato effettivo e scrive `On`/`Off`; con `Auto` e «Riduci
  animazioni» dice «Spenta perché nel telefono è acceso «Riduci animazioni»: accendila qui per averla lo stesso».
- **Il registro `AriaHaptics`** (`AriaHapticLog`, `ReplyHaptics.kt:127`), acceso da `MainActivity` solo con
  `BuildConfig.TEST_VARIANT` (debug e prova): un `FluidHapticTrace` dell'engine sopra l'aptica del tema, e ogni evento nel
  logcat con l'ora e l'esito, senza contenuto.

## 3. Tappa 3 — Le bolle, il testo che arriva e lo stato (§§ 2, 3, 4)

- **`AriaUserBubble`** (`chat/AriaUserBubble.kt`, ripiego di P-63, col commento in testa): lo stesso contratto di
  `FluidUserBubble`; la forma `ContinuousCornerShape(22, 22, 6, 22)` (beccuccio in basso alla fine della riga, specchiato in
  RTL); il vetro `glassSurface(state = canvas, role = Content, tint = primaryContainer Fixed)` solo con
  `LocalFluidCanvasBackdrop` e Android 12+, opaco senza; con l'aurora (`LocalChatAuroraPresent`) `sampleOnce = false` e
  `resampleIntervalMillis = 100`, a riposo il campione unico. Una chiave di semantica (`AriaUserBubbleKey`) dice alle prove
  com'e' fatta. La matita «Modifica e rinvia» sta nello slot `below`, a destra accanto alle frecce, solo sull'ultima domanda.
- **`AriaMarkdown`** (`chat/AriaMarkdown.kt`): `AriaArrival = Streaming.copy(lagMillis = 250, exit = Cut)` [O],
  `AriaMarkdownOptions`, `MathText.rewrite` e il taglio del `[[` aperto (`shown`/`cutOpenChip`: solo mentre arriva, negli
  ultimi 80 caratteri; anche una «[» sola in coda aspetta il pezzo dopo, cosi' il testo mostrato non si accorcia mai).
  **Decisione dei due posti [O]**: la bolla dell'engine (chat e chat nuova) e `ResponseBody` (card dell'overlay) restano due
  fino alla `.8`, ma le regole stanno in questo file e le usano tutti e due (`AnswerBody.kt`: `arrival = AriaArrival`).
- **«Rigenera» taglia** in `MessageSlot` (`VersionSwitcher.kt:99`): `ChatRoute` passa `cut = message.id == liveId`. Con il
  taglio (e col moto ridotto) il posto cambia contenuto **con la chiave del messaggio** (`key(message.id)`, `:109`), non con
  `AnimatedContent`: anche con le transizioni nulle `AnimatedContent` tiene la versione che esce per il fotogramma della
  transizione. Le frecce ‹ › restano col crossfade di prima. `exit = Cut` dell'arrivo resta per la bolla che torna vuota.
- **Lo stato e il ragionamento** (P-05): `ChatSteps.stepOf` (`chat/ChatSteps.kt`) con `toAiStatusStep(language =
  PampaiLanguage.TAG, resolveToolApp)` (l'app dal registro: `MountedCatalog.toolApp`/`appPackage` in `RegistryBuilder.kt`) e
  le due eccezioni [O] (attesa e cambio di servizio con la frase di PampAI); `LiveSteps` li raccoglie con
  `AiStatusStep.append` e aggiorna l'ultimo passo per lo stesso stato ripetuto (ogni `Answering`, ogni secondo d'attesa);
  `ChatUiState.liveSteps` (`ChatViewModel.kt:416, 460`). `AnswerHeader` (`chat/AnswerHeader.kt`): mentre lavora la Perla
  piccola e `FluidAssistantReasoning(working = true, headerModifier = liveRegion Polite)`; a risposta finita i passi
  ricostruiti dal `Run` (`ChatSteps.fromRun`: uno per strumento con l'app; una risposta col modello e senza strumenti ha il
  suo ragionamento; un comando rapido nessun passo) chiusi in «Ci ho lavorato N s». La regola dei 400 ms resta. `RunSteps`
  esce dalla chat (resta nel foglio «Dettagli» e nella card della sessione).
- **La chat nuova** (`LiveBubble`, `ChatMessages.kt:471`): non usa piu' `FluidLiveBubble`. `AriaUserBubble` per la domanda,
  `FluidAssistantBubble` con `header` (Perla e passi), `AriaMarkdown.shown`, `AriaArrival`, chiave `"live"`; esito e riga
  del cambio dalle stesse funzioni dei messaggi salvati (`answerOutcome`, `answerSwitchLine`).

## 4. Tappa 4 — La pagina su `FluidScreen` e la radice dei vetri (§ 1)

- **`ChatRoute` su `FluidScreen`** (`chat/ChatRoute.kt:336`) con la barra dichiarata: `button("menu", Menu,
  "Conversazioni", Navigation)`, `title(Inline | None, subtitle = "Temporanea")`, l'occhio sbarrato per la temporanea (al
  tocco «Questa chat non resta: sparisce quando ne apri un'altra.», notifica della pagina o toast) e `button("nuova", Edit,
  "Nuova conversazione")` quando la chat c'e'. `ChatTopBar.kt` e' cancellato; `ChatListPadding`, `headerHeight`,
  `barIntensity`, `ChatBarRamp`, `smoothStep` e la qualita' del vetro di PampAI non ci sono piu' (li fa la schermata, anche
  per l'overlay); `fluidReadingWidth()` resta solo sul composer.
- **Il fondale** resta di PampAI (fondo, `chatWash`, aurora) registrato per primo in `backdrops.canvas` e passato con
  `LocalFluidCanvasBackdrop` (la schermata non dipinge il suo e non si rende opaca). `ChatBackdrops` ha solo il `canvas`.
- **Il composer** nell'`overlay` (`:357`), ancorato in basso col **suo** `imePadding` e la misura (`onSizeChanged`), che
  rifrange la pila che riceve. `extraBottomPadding` = solo l'altezza del composer. **La tastiera** e' l'ultimo item
  (`KEYBOARD_ITEM_KEY`, `:459`): `Spacer(windowInsetsBottomHeight(WindowInsets.ime.exclude(navigationBars)))`, senza
  semantica: letta nella misura, la schermata non si ricompone a ogni passo dell'IME. Mai `imePadding` sulla schermata.
- **Il fondo**: `listState = scroll.list`, `FluidFollowBottom(scroll)` com'era, il `drawWithContent { if (scroll.positioned)
  … }` sul `modifier` della schermata (nasconde anche l'overlay nei primi fotogrammi: da guardare nel collaudo, passo 1).
  Il tocco sulla riga dei controlli porta in cima con `animateScrollToItem(0)`: la regola dell'engine (`FluidFollowRule`,
  «scrolling → segue solo se in fondo») stacca gia' il seguito durante quello scorrimento, senza codice di PampAI.
- **La radice** (`PampaiRoot.kt:172–174, 303`): `chatStack = chrome.activeBackdrop ?: chatBackdrops.canvas`;
  `homeBackdrop = combine(chatStack, drawerBackdrop)`; `rootBackdrop = if (Home) homeBackdrop else chatStack`; il cassetto
  rifrange `chatStack` (mai se stesso), un menu sopra il cassetto rifrange il cassetto (`drawerBackdrop`), sulle altre
  pagine la pagina.

## 5. Tappe 5 e 6 — Il modello in parole, il consiglio, «Dalle app» (§ 5, § 8)

- **`FluidModelWords`** (`ExactModelPicker.kt`: `AriaModelStrings` italiane, `modelName`, `modelDetail`): il chip dice il
  nome umano col catalogo del servizio (`state.catalogues`, passato da `ChatComposer`); nel foglio il nome in grande, sotto
  i tratti, il prezzo a parole (`cost(info, quota = null)`), le immagini e **in coda** il codice `provider/model`. «Tentativo
  attivo», «Supporto visivo scelto» e «Selezionato» col nome umano.
- **Il consiglio** (`ChatViewModel.kt:566`, `chat/ModelTip.kt`): `FluidModelTip.shouldShow(choice, answers)` con le risposte
  riuscite contate una volta all'apertura (`MessageDao.countAnswers`, `ConversationsRepository.answeredCount`); sotto
  l'ultima risposta finita (`modelTipMessageId`, `ChatMessages.kt:450`: mai mentre Aria scrive, mai sotto una card della
  memoria, dopo le card della memoria nello slot delle azioni); alla prima comparsa `tipShown = true` (resta per quella
  visita); «Scegli» e «No, grazie» la tolgono per sempre. «Scegli» apre `FluidAiStyleGuide(inSheet = true)` in un foglio:
  `onDone` applica lo stile con la strada comune delle impostazioni (`settings/ModelStyles.kt`, `applyModelStyleNow`,
  usata anche da `AssistantSettingsViewModel.applyModelStyle`), `onManual` apre «Modelli» (`openSettingsSection("modelli")`).
  La card e' opaca mentre l'aurora c'e' (il vetro del contenuto campiona una volta).
- **«Dalle app»** (`assist/AssistFileChatRoute.kt`): la domanda in `AriaUserBubble` col segno «Da ‹app›» / «In PampAI»
  sopra (un turno importato senza domanda resta senza bolla); la risposta in testo semplice (`AssistPlainAnswer`, `:426`:
  `FluidRevealingText(color = onSurface, arrival = AriaArrival)`, niente link attivi); il testo che arriva senza card; la
  riga di stato `FluidAssistantStatusRow` col passo `StepWrite` nell'overlay («In coda…» e il suo tag restano); il fondale
  della chat come canvas ereditato al posto di `FluidAmbient(Primary)` (`:171`); l'aptica al passaggio di `busy` da vero a
  falso (`assistChatEndEvent`, `:442`: `done` → `ReplyReady`, `cancelled` → `Stop`, gli altri → `Error`), mai al montaggio.
  Tag ed etichette di prima invariati; nessuna asserzione delle prove di «Dalle app» cambiata.

---

## 6. Prove

### 6.1 Suite completa

Lotto finale `pampai-6b1-finale` (gradle-slots, **PASS**, 883 s): `:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:compileProvaKotlin :app:minifyProvaWithR8
--max-workers=2 --continue`, dopo aver cancellato le tre cartelle `build/test-results/testDebugUnitTest`.

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 130 | 1017 | 0 | 0 | 0 |
| `:feature-assistant` | 54 | 312 | 0 | 0 | 0 |
| `:app` | 16 | 129 | 0 | 0 | 0 |
| **Totale** | **200** | **1458** | **0** | **0** | **0** |

Su `main` erano 1.370: **88 prove nuove** (core +14, feature +69, app +5). `:app:compileProvaKotlin` e
`:app:minifyProvaWithR8` riusciti nello stesso lotto (firma DEBUG: nel worktree non c'e' `local.properties`). Gli APK
`debug` e `prova` firmati e verificati per il Tab li prepara l'orchestratore. Gli screenshot Roborazzi restano esclusi come
sempre (solo con `-Pscreenshots`).

### 6.2 Prove nuove (nomi `@Test` sotto i 50 caratteri)

- `core-assistant`: `AriaFailuresTest` (12: i 429 veri di Groq/OpenRouter/Gemini passati da `AiErrorMapper.map`, giorno e
  minuto, `freeModelCap`, Gemini col `quotaId …PerDay…` = tipo non noto, 20 min senza indizi = giorno, nessun indizio =
  neutra, chiave e rete, salvata come viva, nessuna frase col messaggio del servizio, il risultato porta il caso e mai il
  messaggio), `TypingHapticsStoreTest` (2).
- `app` (`testDebug`): `CopioneLimitTest` (5: `lungo` a pezzi da 12 ogni 15 ms con elenco, tabella e codice; `limite_breve`
  20 s poi risposta; `limite` 75 s poi risposta, il router non conta; `limite_giorno` sempre giorno con «circa 7 min»; il
  contatore riparte al cambio di copione).
- `feature-assistant`:
  - `AutoRetryTest` (12): riprova una volta dopo il conto (75 s) e non la seconda; Annulla; un tocco su «Riprova» lo
    ferma; niente a 30 s, oltre 90 s, per il giorno, dopo un'azione, con la chat dietro o l'app in secondo piano; riprova a
    30 s **dopo le due attese**; il primo stato visto non riprova; la tabella della regola; la domanda riprovata passa
    dall'`AskInput` con `strictToolExecution = true`.
  - `ReplyTickerTest` (5): mai piu' di 12 in un secondo e mai a meno di 84 ms (4.000 caratteri a 12/15 ms, tempo finto);
    fermi entro 500 ms; il primo tick segue il testo visibile (dopo 250 ms) e col testo intero subito; gli spazi e gli
    accenti; una risposta nuova conta da capo.
  - `ReplyHapticsTest` (10, col `FluidHapticTrace` dell'engine): al piu' 12 al secondo nel registro; `Off` → niente tick ma
    `ReplyReady`; chat `CREATED` → niente; Aria che legge → niente tick; schermo spento → niente tick; DC-1b `Auto` +
    «Riduci animazioni» → niente tick, `ReplyReady` ed `Error` si'; `On` → i tick tornano; la riga delle impostazioni
    (stato effettivo, frase, tocco → `On`, sta in «Voce e assistente»); risparmio energetico con `FluidHapticsImpl` e una
    `HapticPort` finta (tacciono `FrequentTick` e `WaitTick`, suonano `ReplyReady` ed `Error`).
  - `ChatHapticsTest` (5): ogni momento una volta (fine, attese, cambio, errore, stop, ascolto, «Sì»/«No»), sulla chat
    salvata e sulla chat nuova; una ricevuta di un'azione fidata `ActionConfirmed` una volta; «Sì» + ricevuta = uno;
    tornare nella chat (ViewModel ricreato su `Done`/`Failed`, impostazioni) non rivibra; il conto del riprovo da'
    `WaitTick`.
  - `AriaMarkdownTest` (5), `ChatBubblesTest` (11), `ChatStepsTest` (5): nessun `[[` aperto in nessun fotogramma e il testo
    mostrato che non si accorcia; il testo salvato invariato; il ritardo `lag + spread ≤ 450`; i due posti con le stesse
    regole; la bolla (azioni, 86%, forma 22/22/22/6, vetro solo col canvas, 100 ms con l'aurora); la matita sotto, solo
    sull'ultima; «Rigenera» senza fotogrammi doppi e le frecce che sfumano; il moto ridotto immediato; la chat nuova con
    bolla, Perla e niente `[[`; l'icona dell'app collegata nel passo (`FluidAssistantStatusAppIcon`); «Ci ho lavorato»
    e il comando rapido senza blocco; una sola Perla animata; le frasi d'errore della chat nuova; i passi in italiano su un
    telefono inglese, l'attesa e il cambio per nome, lo stesso stato che aggiorna l'ultimo passo, i passi dal `Run`.
  - `ChatPageTest` (5): la barra (Conversazioni, Nuova conversazione, «Temporanea» e l'occhio con la frase); il titolo in
    linea; il seguito sulla lista della schermata (struttura); la tastiera ultimo item, senza semantica, mai `imePadding`
    sulla schermata; la radice dei vetri (le tre garanzie, `ChatBackdrops` col solo canvas, `ChatTopBar` tolto).
  - `ModelWordsTest` (3), `ModelTipTest` (4), `AssistChatAlignTest` (4: `assistAnswerHasNoLinks` con un link Markdown e
    un indirizzo nudo, il testo che arriva senza card e la riga di stato, il fondale della chat, l'aptica a fine domanda e
    mai al montaggio).

### 6.3 Prove esistenti toccate (asserzioni cambiate per forza, motivate)

- `UiCorrectionsTest`: il chip del modello si cerca col nome umano (`"Modello: ${modelName(model, emptyMap())}"` al posto di
  `"Modello: groq / text-fixture"`): § 5.1 vuole proprio che `provider / model` sparisca dal chip.
- `ContextRingUiTest`: il composer di prova rifrange `rememberChatBackdrops().canvas` (la pila `chrome` non c'e' piu').
- `ChatScreenshots` (Roborazzi, fuori dal giro normale): senza `ChatTopBar` (una barra coi due tasti) e senza
  `ChatListPadding`; **non** sono ancora su `FluidScreen` (la lista resta quella delle fotografie, perche' le prove del flusso
  scorrono `flow-conversation`). Compilano; non le ho fatte girare (`-Pscreenshots`).
- Tutte le prove di oggi verdi, in particolare `DataStartupWiringTest`, `StartupScreenTest`, `EntryHomeTest`,
  `ExperienceArchitectureTest`, `NavigationInputTest`, `ItalianOnEnglishPhoneTest`, `AriaPearlTest`, `AriaDrawerTabletTest`,
  `FromAppsSearchUiTest`, `AssistUiTest`, `AssistFileChatUiTest`, `AssistTextChatUiTest`, `AssistImportUiTest`,
  `AssistMailUiTest`, `RunEvidenceRenderTest`, `ToolResultCardsTest`, `UiCorrectionsTest`, `MigrationsTest`.

### 6.4 Cose che le prove al PC non coprono (e perche')

- **§ 9.1.3–5, il seguito dentro `FluidScreen` in movimento** (40 messaggi aperti in fondo al primo fotogramma, la risposta
  che cresce e il dito che stacca, la riga dei controlli che riporta in cima e stacca): **non si possono pilotare in
  Robolectric**. Col dispatcher di serie delle prove Compose l'effetto di `FluidFollowBottom` riprende **dentro la misura
  della lista** quando un item si compone (`performMeasureAndLayout called during measure layout`, da
  `FluidFollowBottom.jumpToEnd`, `FluidFollowBottom.kt:206, 261`); col `StandardTestDispatcher` come contesto degli effetti
  lo stato del ViewModel non arriva piu' alla pagina. Sul telefono gli effetti riprendono al fotogramma dopo, quindi non e'
  un difetto dell'app; restano: la prova strutturale (`followBottomRunsOnTheScreenList`), il collaudo (passi 1 e 2) e la
  **richiesta di prova P-45** all'engine (le prove di `FluidFollowBottom` dentro `FluidScreen`, oggi assenti).
- **Il ritardo del testo** (§ 9.2.5) si prova sulla costante (`lag + spread ≤ 450`) e sul percorso (`AriaArrival` nei due
  posti): la misura vera carattere per carattere e' del collaudo (video, passo 2).
- **Le ricomposizioni della schermata con l'IME** (§ 9.1.6): Robolectric non fa salire la tastiera; e' provata la strada
  (l'ultimo item misurato, niente `imePadding` sulla schermata, niente letture dell'IME in composizione).
- **L'aptica di sistema spenta** e la **scala delle animazioni di One UI**: solo sul Tab S9 (passi 3 e 4).
- `FromAppsSearchUiTest` (indice FTS vero e tempi veri) e' caduto una volta per giro in due suite col PC molto carico
  (ogni volta una prova diversa, sempre «1 risultato» non ancora visibile) e passa 22/22 da solo e nella suite finale:
  instabilita' di tempi della prova, non di questo pacchetto (il codice di «Dalle app»/ricerca non e' toccato).
  `MemoryClassificationIntegrationTest.actualEngineNeverPublishes…` e' caduto **una volta** in un giro intermedio (cambia le
  chiavi esterne di SQLite mentre un'altra transazione e' aperta, prima di toccare codice di PampAI) ed e' verde in tutti gli
  altri; `core-assistant` in quel giro non era cambiato.

---

## 7. Il collaudo (§ 10): cosa e' pronto nel ramo

Il collaudo sul Tab S9 e sull'emulatore **non l'ho fatto io**: lo organizza l'orchestratore (finestra chiesta al thread
dell'engine, col copione). Nel ramo c'e' tutto quello che serve.

### 7.1 I copioni del servizio finto (`app/src/diProva/.../prova/ScriptedProvider.kt`)

Senza rete e senza chiavi, come PA-18. Il contatore delle chiamate sta nel `CopioneState` (le preferenze del copione) e
riparte a ogni cambio di copione. Contano solo le domande vere (non quelle del router con `jsonSchema`).

| Copione | Cosa fa | Cosa mostra |
|---|---|---|
| `lungo` | una risposta di ~4.000 caratteri (titolo, elenco, tabella, blocco di codice, chip `[[impostazioni:chiavi]]` in coda), a pezzi da 12 caratteri ogni 15 ms | il testo che arriva, il tick per carattere, i fotogrammi |
| `limite_breve` | 1ª chiamata: 429 «tokens per minute (TPM)», `retry-after: 20`; 2ª: la risposta | l'attesa **dell'engine** («Groq ha raggiunto il limite: riprovo fra 20 s») con due `WaitTick` (inizio e riprovo) |
| `limite` | 1ª chiamata: 429 «requests per minute (RPM)», `retry-after: 75`; 2ª: la risposta | il **riprovo di PampAI** («Riprovo fra 1 min 15 s · Annulla»), il conto, due `WaitTick` (partenza e riprovo) |
| `limite_giorno` | sempre un 429 «requests per day (RPD)», «try again in 7m12s» | «Hai finito le domande gratuite di oggi con Groq. Tornano fra circa 7 min. Puoi aspettare, o aggiungere la chiave di un altro servizio.», «Apri le chiavi» |
| `errore`, `testo`, `strumento` | come prima | |

```
adb shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione lungo
adb shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione limite_breve
adb shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione limite
adb shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione limite_giorno
adb shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione spento
```

Nota per i copioni del limite: il copione vale per **ogni** servizio. Con la riserva automatica accesa e due chiavi
verificate, la seconda chiamata la prende l'altro servizio («Ha risposto Gemini: Groq era al limite») e il riprovo di
PampAI non si vede. Per i passi 5 e 6 la PampAI di prova deve avere **una sola** chiave verificata (quella finta del copione)
oppure la riserva automatica spenta; «Usa ‹servizio›» si vede solo con due chiavi verificate (vedi il passo 6).

### 7.2 Il registro dell'aptica (`AriaHaptics`)

Solo nelle build di prova (`BuildConfig.TEST_VARIANT`, `debug` e `prova`): `MainActivity` avvolge la radice in
`AriaHapticLog(enabled = true)`, che installa un `FluidHapticTrace` dell'engine sopra l'aptica del tema e scrive ogni
evento nel logcat, senza contenuto:

```
adb logcat -s AriaHaptics
I AriaHaptics: t=123456 evento=FrequentTick esito=Played
I AriaHaptics: t=123540 evento=FrequentTick esito=Played
I AriaHaptics: t=124020 evento=ReplyReady esito=Played
```

`t` e' l'orologio monotono in millisecondi (per le differenze), `esito` la stima del registro dell'engine (`Played`,
`Merged`, `Dropped`). E' la misura principale delle vibrazioni; `dumpsys vibrator_manager` e' il controllo incrociato e
**prima del collaudo** va provato una volta sul Tab S9 per vedere cosa stampa (storico corto, vibrazioni vicine forse
raggruppate). Nella release il registro non c'e' (il ramo e' spento da una costante).

### 7.3 I passi (variante `debug`, poi `prova` con R8)

> **Giro 2:** questi passi sono sostituiti dai due copioni del § 11.4 (Tab senza impostazioni di sistema, emulatore
> per il resto, e la parte di Alessio). Restano qui per la storia; le frasi e i tick sono gia' quelli nuovi.

Regole di `brief-comune.md`: mai `dev.pampa.pampai`; `--user 0`; niente strumenti che scrivono; i video analizzati con
`google/gemini-4-neon`, con la sezione «Difetti visivi in tutta l'app». **I passi 3 e 4 toccano impostazioni del Tab
condiviso** (aptica di sistema, «Riduci animazioni»): nel copione della finestra, col valore letto prima e rimesso alla
fine, e col sì di chi da' la finestra.

1. **La chat aperta.** La barra coi tasti di vetro come «Dalle app» (G1): «Conversazioni» a sinistra, la matita «Nuova
   conversazione» a destra, il titolo piccolo; in una chat temporanea il sottotitolo «Temporanea» e l'occhio sbarrato
   (al tocco: «Questa chat non resta: sparisce quando ne apri un'altra.»). Il fumetto 22/22/22/6 a una, due e sei righe, in
   chiaro e in scuro (G2), **anche nella prima domanda di una chat nuova**; la matita sotto la bolla, a destra, accanto
   alle frecce. I fondi di chat e «Dalle app» uguali (G7). All'apertura di una chat lunga, cosa si vede nei primi
   fotogrammi (**il composer compreso**, che resta nascosto finche' la lista non e' in fondo). Nella riga di stato i due
   segni accanto (la Perla e l'icona dell'app o il glifo).
2. **Copione `lungo`, con l'aurora accesa e le bolle di vetro in vista.** Il testo arriva morbido, l'elenco nasce elenco,
   nessun `[[`, nessun salto. Fotogrammi a 120 Hz: `adb shell dumpsys gfxinfo dev.pampa.pampai.debug reset` prima,
   `adb shell dumpsys gfxinfo dev.pampa.pampai.debug framestats` dopo (nel report: percentili e fotogrammi oltre 8,3 ms).
   Un video della risposta per misurare il ritardo del testo (**entro 450 ms + un fotogramma**, esclusa l'ultima parola a
   meta'). «Rigenera» taglia (nessun fotogramma con le due risposte), le frecce ‹ › sfumano.
3. **L'aptica**, dal registro `AriaHaptics` (e `dumpsys vibrator_manager` accanto): durante la risposta mai piu' di 12
   `FrequentTick` in un secondo e mai due a meno di 84 ms; alla fine `ReplyReady` (un colpo diverso); tornare dalle
   impostazioni non rivibra; con l'aptica di sistema spenta da One UI niente vibrazioni (il registro scrive lo stesso: qui
   conta `dumpsys`).
4. **DC-1b.** Con «Riduci animazioni» acceso (controllare `adb shell settings get global animator_duration_scale` = 0)
   niente `FrequentTick` e `ReplyReady` si'; in Impostazioni › Voce e assistente la riga «Vibrazione mentre scrive» e'
   spenta e dice «Spenta perché nel telefono è acceso «Riduci animazioni»: accendila qui per averla lo stesso»;
   accendendola i tick tornano (sempre al piu' 12 al secondo).
5. **Copione `limite_breve`:** «Groq ha raggiunto il limite: riprovo fra 20 s», nel registro **due** `WaitTick` (quando
   l'attesa comincia e quando Aria riprova, mai uno al secondo), poi la risposta. **Copione `limite`:** «Groq ha raggiunto il
   limite al minuto.» (senza numero) e sotto «Riprovo fra 1 min 15 s · Annulla» che conta, un `WaitTick` alla partenza (forse
   `Merged` con l'`Error`) e uno quando Aria riprova, la risposta dopo il riprovo; un secondo giro (rimettere il copione `limite` per azzerare il
   contatore) con «Annulla».
6. **Copione `limite_giorno`:** la frase del giorno con «Apri le chiavi» (e «Usa ‹servizio›» se ci sono due chiavi
   verificate; altrimenti si prova solo al PC, `AutoRetryTest`/`AriaFailuresTest`). **Copione `errore`:** la frase
   dell'errore e il colpo `Error`.
7. **Uscire a meta' risposta (Home):** la notifica a fine risposta con la frase nuova (la stessa della chat); il tocco
   riapre la chat.
8. **«Dalle app»** con i dati di prova della `.6a` («App di prova», «Altra app»): una chat dei file e una di testo con la
   domanda nella bolla, la risposta in testo semplice (nessun link attivo), il testo che arriva senza card, la riga di stato
   sopra il campo, il colpo a fine domanda.
9. **`prova` (R8):** gli stessi passi 1, 2, 5 uguali alla `debug`; 0 crash, ANR, SEC-35; `.debug` disinstallata alla fine,
   produzione intatta, le impostazioni del Tab rimesse com'erano.

**Emulatore con la CPU limitata (obbligatorio):** il passo 2 su `Medium_Phone` con `-gpu host -cores 2`, col lucchetto
comune (`emu-lock.ps1`); il testo non resta indietro piu' che sul Tab, nessun salto, i fotogrammi nel report; disinstallare
prima di rilasciare il lucchetto.

---

## 8. Decisioni [O] prese qui, ripieghi, richieste all'engine

### 8.1 Decisioni [O]

- **I due posti del Markdown** restano due fino alla `.8`, con le regole in `AriaMarkdown.kt` (§ 3.3 del brief).
- **`lagMillis` 250** (non 300): ogni carattere comincia a comparire entro 450 ms + un fotogramma dal suo arrivo (esclusa
  l'ultima parola a meta'). Se nel collaudo un elenco o una tabella nascono male, si torna a 300.
- **Le frasi del limite e del riprovo**: quelle del § 1 qui sopra; nella riga di stato dell'attesa e del cambio di servizio
  la frase di PampAI (coi servizi per nome) al posto di quella dell'engine.
- **La strada della tastiera**: l'ultimo item misurato con `windowInsetsBottomHeight(ime − barre di navigazione)`, il
  composer col suo `imePadding` nell'overlay, `extraBottomPadding` = solo il composer. Nessuna misura delle ricomposizioni
  al PC (vedi § 6.4).
- **Il riprovo da solo**: una domanda «ha fatto un'azione» se ha una ricevuta qualunque, uno strumento che il registro dice
  azione, o una conferma chiesta.
- **La risposta salvata senza strumenti** ha un passo di ragionamento (cosi' «Ci ho lavorato N s» c'e' anche riaprendo la
  chat, come dal vivo); un comando rapido nessuno.
- **G3** (nessun segno «Aria» su ogni risposta: il segno e' la Perla mentre lavora e «Ci ho lavorato …» dopo) e **G4** (il
  contrasto delle icone sotto la risposta e' della `.6b2`): decisioni del brief, applicate.
- **Il taglio di «Rigenera»** con la chiave del messaggio: quando la versione viva smette di esserlo (alla domanda dopo) il
  posto torna su `AnimatedContent` e il contenuto si ricrea una volta, senza movimento (il testo e' gia' tutto).

### 8.2 Ripieghi in attesa dell'engine

| Ripiego | File | Lo toglie |
|---|---|---|
| `AriaUserBubble` (forma 22/22/22/6 e vetro) | `chat/AriaUserBubble.kt` | P-63, nella `.6b3` (la matita resta in `below`) |
| «Dalle app» in testo semplice (`AssistPlainAnswer`) | `assist/AssistFileChatRoute.kt` | P-43, nella `.6b2` |
| il `[[` aperto in coda nascosto mentre arriva | `chat/AriaMarkdown.kt` | P-60 (il difetto del codice), nella `.6b2` |
| `FluidFollowBottom` dentro `FluidScreen` provato solo nella struttura | `ChatPageTest` | P-45, nella `.6b3` |
| il tipo del limite di Gemini non noto (frase neutra) | `core-assistant/.../chat/AriaFailures.kt` | P-62 (gruppo 3) |
| il tick per carattere stimato coi numeri di `FluidTextArrival` | `chat/ReplyTicker.kt` | nessuna richiesta |

`FluidQueuedBubble` (la domanda in coda) resta dell'engine: quando parte, la bolla cambia forma (sono due item diversi). Lo
chiude P-63.

### 8.3 Note per l'engine (nessun difetto bloccante trovato)

- **P-45 (gia' nel gruppo 1):** `FluidFollowBottom` dentro `FluidScreen` non e' provato dall'engine, e al PC non si riesce a
  provarlo da fuori: l'effetto riparte dentro la misura della lista col dispatcher delle prove Compose
  (`FluidFollowBottom.kt:206` → `jumpToEnd`, `:261–262`). Servirebbe una prova dell'engine (o un modo di pilotarlo, per
  esempio un `FluidChatScroll` che salti in fondo nella misura invece che in un effetto).
- **`AnimatedContent` col taglio:** per una sostituzione «di colpo» l'engine potrebbe dare un `MessageSlot`/`FluidSlot` che
  tagli senza tenere la versione che esce (oggi la `exit = Cut` di `FluidTextArrival` vale solo dentro la stessa bolla).
- **`FluidAssistantBubble.actions`** e' una `RowScope`: card e righe a tutta larghezza dentro si schiacciano. Una `Column`
  (o uno slot `below` a colonna) eviterebbe a ogni app di avvolgerlo.

---

## 9. Dubbi aperti per l'orchestratore

1. **Copioni del limite e chiavi**: valgono per ogni servizio; con la riserva accesa e due chiavi verificate la seconda
   chiamata la prende l'altro servizio e il riprovo di PampAI non si vede. Nel copione della finestra: **una sola** chiave
   verificata (quella finta) o la riserva spenta; «Usa ‹servizio›» al Tab solo con due chiavi.
2. **Il consiglio del modello** compare dopo 5 risposte riuscite **in tutte le conversazioni** (non temporanee): sul Tab
   la PampAI di prova ne avra' poche; per vederlo servono 5 domande col copione `testo`.
3. **«Vibrazione mentre scrive»** sta in Impostazioni › **Voce e assistente** (la sezione dell'assistente del brief): la
   `.9` la sposta nella pagina nuova.
4. **Il composer nascosto nei primi fotogrammi** di una chat lunga: e' voluto (§ 1.5), ma va guardato nel passo 1; se si
   vede la cima della conversazione serve un `positioned` nella schermata (richiesta all'engine).
5. Le **schermate Roborazzi** della chat non sono ancora su `FluidScreen` (§ 6.3): vanno rifatte quando si rifanno le
   fotografie.

## 10. Risorse

Nessun dispositivo ne' emulatore usato. Build solo da `gradle-slots`, `--max-workers=2`, `--rerun` sulle prove. Nessuna
chiave vera; nessuna lettura di `local.properties` (nel worktree non c'e': le varianti `prova`/`release` si firmano DEBUG, il
che basta per compilare e per R8, non per installare la `prova` sul Tab: l'APK firmato lo prepara l'orchestratore).

---

## 11. Correzioni del giro 1

I due verbali del giro 1 (`revisioni/F6b1-verifica1-opus.md`, `revisioni/F6b1-verifica1-sonnet.md`) dicevano **SI UNISCE**,
senza bloccanti. Qui sono chiusi tutti i rilievi (Opus 1–10, Sonnet 1–8), le sei modifiche che lasciavano le prove verdi
(Sonnet M1–M7) e le aggiunte al collaudo (Sonnet § C). Base: `0dcfdab`; `engine/` resta a `9ef28de4`.

### 11.1 Decisione nuova di Alessio (10/12, notte): l'attesa per un limite

Scritta anche nel brief (§ 7.5, e §§ 6.3 e 7.1 aggiornati). Durante un'attesa per un limite **niente tick ogni secondo**:
**un tick quando l'attesa comincia e uno quando Aria riprova**, per le attese dell'engine e per il conto del riprovo da
solo. Anche questi due tick **seguono l'interruttore «Vibrazione mentre scrive»** (spento, o `Auto` con «Riduci
animazioni» acceso = nessuna vibrazione d'attesa). Fine risposta ed errori restano come sono.

- Il `ChatViewModel` toglie i `WaitTick` che il tracker dell'engine darebbe a ogni secondo e ne mette due
  (`ChatViewModel.waitTicks`: il primo stato d'attesa; il passaggio dall'attesa a un altro stato al lavoro; niente tick se
  l'attesa finisce con un cambio di servizio, uno stop o un errore, che hanno il loro colpo).
- Il conto del riprovo da solo suona un `WaitTick` quando parte e uno quando scatta; niente a ogni secondo
  (`AutoRetryClock` non ha piu' `onTick`).
- `ReplyHaptics` suona il `WaitTick` solo se l'interruttore permette i tick (`typing.allowsTicks(reducedMotion)`).
- Il tick d'inizio del conto cade subito dopo il colpo `Error` della risposta fallita: se sono a meno di 70 ms l'engine li
  fonde (`Merged` nel registro). Si sente un colpo solo; va bene così (scritto nel brief).
- Prove: `ChatHapticsTest.everyMomentLeavesItsEventOnce` (attesa con cambio: un tick; attesa e riprovo: due tick),
  `ChatHapticsTest.autoRetryTicksAtStartAndRetry` (75 s: un tick alla partenza, nessuno nei 74 secondi, uno al riprovo),
  `ReplyHapticsTest.offSilencesTicksNotTheEnd` (spento: il `WaitTick` non suona) e
  `ReplyHapticsTest.ticksAtMostTwelvePerSecondInTrace` (acceso: suona).

### 11.2 Rilievo per rilievo

| Rilievo | Cosa ho fatto | Prova |
|---|---|---|
| **Opus 1 / Sonnet 1** — la rotazione toglie il riprovo e lo consuma | `ChatRoute` passa `isChangingConfigurations` (`chat/ChatRoute.kt:140`); `onChatHidden(changingConfigurations)` mette il conto in pausa (`AutoRetryClock.hold`/`resume`, `chat/AutoRetry.kt:140`; `chat/ChatViewModel.kt:845`); il riprovo si segna solo quando scatta (`ChatViewModel.kt:534`) o con «Annulla» (`:499`) | `AutoRetryTest.rotationKeepsTheCountdown`, `leavingDoesNotSpendTheRetry`, `cancelSpendsTheRetry` |
| **Opus 2 / Sonnet 5** — le frasi del limite | `AriaFailures.text(failure, limited, autoRetrying)` (`core-assistant/.../chat/AriaFailures.kt:142`): «Groq ha raggiunto il limite di richieste al minuto.», «Puoi riprovare fra 1 min 15 s.» (mai «riprova», mai «per un minuto»); col conto sotto nessun numero nella frase (`AssistantMessage` passa `autoRetry != null`); `waitWords` minuti e secondi (`:170`), anche nella riga del conto («Riprovo fra 1 min 15 s») e nella riga di stato dell'attesa; «Annulla» si legge «Annulla il riprovo» (`chat/ChatMessages.kt:464`); `NO_KEYS` ha «Apri le chiavi» (`AriaFailures.kt:55`) | `AriaFailuresTest.limitPhrasesOneNumberAndWhatToDo`, `noKeysOffersTheKeysButton`, `ChatBubblesTest.autoRetrySpokenOnceAndCancelIsClear` |
| **Opus 3 / Sonnet 2** — il taglio legato a `liveId` | `MessageSlot` con **un solo** `AnimatedContent` (`chat/VersionSwitcher.kt:100`): il taglio sono transizioni nulle e la versione che esce non si disegna; il valore del taglio si legge sempre aggiornato (le lambda di `AnimatedContent` restano quelle della composizione in cui il figlio e' entrato) e `content` si chiama in un posto solo (con due chiamate la versione che esce perdeva lo stato). Il taglio lo decide il messaggio che nasce, `PENDING`/`STREAMING` (`slotCuts`, `chat/ChatRoute.kt:535`), non `liveId`: la prima freccia sfuma, la risposta di prima non si ricrea alla domanda dopo, «Ci ho lavorato» aperto resta aperto | `ChatBubblesTest.regenerateThenFirstArrowFades` (taglio, stato che resta, prima freccia che sfuma), `ChatPageTest.regenerateCutsOnThePage` (sulla pagina vera) |
| **Opus 4** — «Dalle app» vibra con la pagina dietro | il colpo di fine solo con la pagina `RESUMED`; `wasBusy` si aggiorna sempre (`assist/AssistFileChatRoute.kt:158`) | `AssistChatAlignTest.noHapticsWithThePageBehind` |
| **Opus 5** — il consiglio del modello segue la persona | `tipHere` si azzera aprendo un'altra conversazione e con «Nuova chat» (`chat/ChatViewModel.kt:1046` e `newConversation`); mai nelle chat temporanee (`temporaryOpen`, `:584`) | `ModelTipTest.tipStaysOnlyInItsChat`, `neverInTemporaryChat` |
| **Opus 6** — il riprovo sotto una risposta fallita vecchia | l'ultima risposta di Aria, e solo se e' fallita (`chat/ChatViewModel.kt:522`) | `AutoRetryTest.onlyTheAnswerJustFailedCountsDown` |
| **Opus 7** — il «Sì» con un'azione fallita zittisce la dopo | la prima ricevuta nuova di una scrittura dopo il «Sì» si lega a lui (qualunque esito) e non suona; le altre suonano quando riescono (`chat/ChatViewModel.kt:732`) | `ChatHapticsTest.yesThenFailedActionKeepsTheNext`; restano verdi `trustedActionReceiptConfirmsOnce`, `yesInSheetAndReceiptSoundOnce` |
| **Opus 8** — il tracker regge solo grazie a `reset()` | il raccoglitore guarda stato **e** conversazione mostrata: il primo stato dopo un cambio di conversazione arriva al tracker in silenzio (una chat nuova che nasce a meta' domanda no) (`chat/ChatViewModel.kt:688`); la fixture ha `showConversation` | `ChatHapticsTest.backToFinishedChatWithoutReset` |
| **Opus 9 / Sonnet B** — prove che leggono il sorgente | diventano prove di comportamento: il riprovo manda la **stessa** `AssistantRequest` di «Riprova» (`AutoRetryTest.autoRetrySendsTheRetryRequest`) e «Rigenera» sul motore vero ha la validazione stretta (`StrictToolExecutionTest.rigenera - un argomento sbagliato non parte`); la tastiera e' l'ultimo item letto dalla lista (`IndexForKey`, `ChatPageTest.keyboardItemLastAndWithoutSemantics`); le tre garanzie dei vetri sono in `rememberRootGlass` (`PampaiRoot.kt:581`) e si provano con vetri finti (`ChatPageTest.rootGlassKeepsItsThreeGuarantees`); il chip non ha il codice (`UiCorrectionsTest`, `assertDoesNotExist`). **Restano strutturali**: il seguito dentro `FluidScreen` (§ 6.4), «mai `imePadding`», il titolo `None` della chat nuova (montarla fa ripartire il seguito dentro la misura). **§ 9.1.5** (la riga dei controlli porta in cima e stacca): **non** sono riuscito a provarla, per lo stesso motivo del § 6.4; resta nel collaudo | come a sinistra |
| **Opus 10** — KDoc staccata | `toolApp`/`appPackage` sopra la KDoc di `MountedCatalog` (`core-assistant/.../tools/RegistryBuilder.kt:44`) | compila |
| **Sonnet 3** — «Gratis» senza dati di prezzo | `modelCost` (`chat/ExactModelPicker.kt:62`): prezzo dell'engine se c'e'; «Gratis, con un tetto al giorno» solo per un modello gratuito o del catalogo di Groq/Gemini (la regola di `AiFileCost.of`); senza dati «Prezzo non noto» | `ModelWordsTest.noPriceDataIsNeverFree` (catalogo assente, fuori catalogo, OpenRouter senza prezzo, a pagamento, gratuito); `sheetRowHasTraitsCostAndCodeLast` corretto e motivato |
| **Sonnet 4** — «Usa ‹servizio›» rimbalza; «Sono al limite X e Y» non vero | `ChatViewModel.limitedProviders` (`:626`): i servizi al limite per ogni domanda dai run salvati della conversazione (anche le versioni sorelle); `AssistantMessage` esclude loro e i provati da «Usa …» (`chat/ChatMessages.kt:283`); la frase conta solo i cambi `RATE_LIMITED` (`AssistantTexts.limited`, `:93`) | `AriaFailuresTest.severalLimitedOnlyWhenTrue` |
| **Sonnet 6** — TalkBack ogni secondo; il riprovo non si annuncia | la riga di stato e' regione viva, ma durante un'attesa solo al primo secondo (`WaitSpeech`, `chat/AnswerHeader.kt:183`); il conto ha una regione viva con una frase ferma «Riprovo da sola fra 1 min 15 s. Puoi annullare.» (`chat/ChatMessages.kt:447`) | `ChatBubblesTest.waitIsSpokenOnceNotEverySecond`, `autoRetrySpokenOnceAndCancelIsClear`; il parlato vero nel collaudo |
| **Sonnet 7** — raffica di tick alla ricomposizione | il primo testo che il giro vede e' «gia' visto» (`ReplyTicker.skip`, `chat/ReplyTicker.kt:50`; `chat/ReplyHaptics.kt:97`) | `ReplyTickerTest.textAlreadyShownDoesNotTick`, `ReplyHapticsTest.recomposedMidAnswerNoBurst` |
| **Sonnet 8** — il nome di «Riduci animazioni» | § 11.3 qui sotto; il controllo vero nel collaudo (passo 4) | — |
| **Sonnet 9** — il ritmo dell'attesa | deciso da Alessio il 10/12 (§ 11.1) | come al § 11.1 |
| **M1** — il distacco minimo sale | il pavimento: a passo di Groq almeno 11 tick al secondo, media ≤ 90 ms, passo piu' corto 84 ms | `ReplyTickerTest.groqPaceTicksAtFullRate` |
| **M2** — `cut` non arriva a `MessageSlot` | la pagina vera | `ChatPageTest.regenerateCutsOnThePage` |
| **M3** — `immediate` spento con «Riduci animazioni» e `On` | il primo tick entro due fotogrammi | `ReplyHapticsTest.reducedMotionOnTicksAtOnce` |
| **M4** — `RESUMED` diventa `STARTED` | chat montata `STARTED`: niente | `ReplyHapticsTest.startedButNotResumedPlaysNothing` |
| **M5** — la finestra dei chip si accorcia | un `[[segue:…` di 68 caratteri non si vede in nessun punto mentre arriva | `AriaMarkdownTest.longOpenChipHiddenWhileArriving` |
| **M6** — la `liveRegion` sparisce | la regione viva del passo in corso, e zitta dal secondo secondo d'attesa | `ChatBubblesTest.waitIsSpokenOnceNotEverySecond` |
| **M7** — codice morto in `ReplyTicker.poll` | tolto il ciclo di scadenza e `ExpireMillis` (`chat/ReplyTicker.kt:71`): il tick che suona si porta via i dovuti passati | le prove del ticker restano verdi |

### 11.3 Il nome di «Riduci animazioni» su One UI (Sonnet 8)

Su One UI in italiano la voce dovrebbe essere **Impostazioni › Accessibilità › Miglioramenti visibilità › «Riduci
animazioni»** (nelle versioni vecchie di One UI si chiamava «Rimuovi animazioni»). Non ho un dispositivo: il nome l'ho
dalla conoscenza delle versioni di One UI, **non** controllato sul Tab. La frase della riga resta «Riduci animazioni»; nel
collaudo (passo 4) si annota il nome vero e il valore di `animator_duration_scale` dopo averla accesa. Se il nome è
diverso, si cambia una costante (`typingHapticsSubtitle` in `AssistantSettingsItems.kt`).

### 11.4 Il collaudo in due copioni (giro 2, Sonnet 11: sostituisce il § 7.3 e le aggiunte del giro 1)

Il collaudo di prima durava circa 60 minuti, e quasi tutto cambiava impostazioni di sistema del Tab condiviso. Ora sono
**due copioni separati**: il Tab senza toccare impostazioni di sistema, l'emulatore per tutto quello che le cambia. Quello
che serve una persona lo fa **Alessio a mano**, quando vuole.

**Regole comuni.** `--user 0` su ogni `am broadcast`, `install`, `uninstall`; solo i pacchetti di prova
(`dev.pampa.pampai.debug`, e `dev.pampa.pampai.prova` all'ultimo passo del Tab), mai `dev.pampa.pampai`; il servizio finto
della variante di prova coi copioni, senza rete e senza chiavi vere; una sola chiave verificata (quella finta del copione),
cosi' il riprovo di PampAI si vede (con due servizi l'engine passerebbe da solo all'altro). Tocchi, schermate e video con
gli strumenti dei dispositivi; `adb` solo per `logcat`, `dumpsys`, `am broadcast`, `install`/`uninstall`, `settings get`.

Il copione si cambia cosi' (vale per tutti i nomi: `lungo`, `limite_breve`, `limite`, `limite_giorno`, `chiave`, `rete`,
`senza_chiave`, `testo`, `errore`, `spento`):

```
adb shell am broadcast --user 0 --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione <nome>
```

| Copione | Cosa fa | Cosa si vede |
|---|---|---|
| `chiave` | sempre un 401 di Groq passato dal mapper dell'engine | «Groq ha rifiutato la chiave: forse è scaduta o è stata tolta.» e «Apri le chiavi» |
| `rete` | sempre la rete che manca, prima di ogni testo | «Niente rete: controlla la connessione. La domanda resta qui.» e «Riprova» |
| `senza_chiave` | il modello senza chiave (`NO_KEYS`, come lo dice l'orchestratore) | «Nessuna chiave verificata: aggiungine una nelle impostazioni.» e «Apri le chiavi» |

#### A. Tab S9, circa 23 minuti, senza cambiare impostazioni di sistema

Niente TalkBack, niente aptica di sistema, niente «Riduci animazioni», niente rotazione, niente cambio di tastiera, niente
tema di sistema. L'unico interruttore che si tocca e' quello **dell'app** («Vibrazione mentre scrive»), rimesso su «Auto»
alla fine.

| Min | Cosa | Catture e registri | Cosa si guarda |
|---|---|---|---|
| 0–2 | **Preparazione.** `device_open` del Tab; `adb install --user 0 -r` della `debug`; **solo letture**, annotate: `settings get global animator_duration_scale`, `settings get system font_scale`, `settings get system haptic_feedback_enabled`; `adb logcat -c`; copione `lungo` | — | niente di sporco all'avvio |
| 2–7 | **Chat e `lungo`.** Una chat con domande di una, due e sei righe; `dumpsys gfxinfo dev.pampa.pampai.debug reset`, una domanda col copione `lungo` (aurora accesa, bolle di vetro in vista), poi `framestats`; durante la risposta la tastiera a schermo su e giu', e il dito che risale di poco; «Rigenera» e, finita la risposta, la **prima** freccia ‹; una seconda domanda col blocco «Ci ho lavorato N s» aperto | **C1** la chat appena aperta (barra, titolo piccolo, bolle 22/22/22/6, matita); **C2** a meta' risposta; **C3** a risposta finita col blocco aperto; **video V1** di 15 s della risposta e di «Rigenera» (i fotogrammi si tagliano dopo); `logcat -s AriaHaptics`: per i `FrequentTick` quanti `Played`/`Merged`/`Dropped`, intervallo minimo, massimo in un secondo; `framestats` (percentili, fotogrammi oltre 8,3 ms) | il testo arriva morbido, nessun `[[`; «Rigenera» taglia (in V1 mai le due risposte nello stesso fotogramma), la prima freccia sfuma; il seguito si ferma col dito e non torna giu' da solo; mai piu' di 12 tick al secondo, mai due a meno di 84 ms; `ReplyReady` alla fine |
| 7–10 | **L'interruttore dell'app.** Impostazioni › Voce e assistente › «Vibrazione mentre scrive»: **Spento**, copione `limite_breve`, una domanda; poi **Acceso**, `limite_breve`, una domanda; poi di nuovo **Auto** | **C4** la riga dell'interruttore (il sottotitolo nomina anche le attese); **C5** la riga di stato «Groq ha raggiunto il limite: riprovo fra 20 s»; registro `AriaHaptics` delle due domande | Spento: nessun `WaitTick` e nessun `FrequentTick`, `ReplyReady` si'. Acceso: **due** `WaitTick` (inizio dell'attesa; e circa un secondo dopo «riprovo fra 1 s», quando la richiesta riparte, non col primo testo), nessuno al secondo |
| 10–16 | **Il riprovo da solo (`limite`, 75 s).** Una domanda; a circa 40 s di conto **Home** e ritorno dopo 10 s; «Riprova» a mano. Poi `limite` di nuovo (azzera il contatore), una domanda, **«Annulla»** a meta' conto | **C6** frase e conto appena partiti; **C7** dopo Home e ritorno; **C8** dopo «Annulla»; registro `AriaHaptics` | la frase e' «Groq ha raggiunto il limite al minuto.» **senza numero**, prima e dopo la partenza del conto (non si accorcia); sotto «Riprovo fra 1 min 15 s · Annulla» che scende; registro: `Error` (forse `Merged`), un `WaitTick` alla partenza, nessuno al secondo, un `WaitTick` quando Aria riprova, `ReplyReady`. Dopo Home: il conto non c'e' piu' e la frase **non** dice un'attesa falsa; «Riprova» parte. Dopo «Annulla»: la frase resta uguale, senza numero |
| 16–19 | **Gli errori.** Uno dopo l'altro `limite_giorno`, `chiave`, `rete`, `senza_chiave`: una domanda, una schermata, il tocco sul tasto («Apri le chiavi» apre le chiavi, «Riprova» riprova), indietro | **C9–C12** una per copione | le frasi nuove (il limite del giorno dice «Puoi aspettare, o aggiungere la chiave di un altro servizio.» accanto a «Apri le chiavi»), i tasti; un `Error` per domanda nel registro |
| 19–21 | **Fuori dalla chat.** `lungo`, Home a meta' risposta: la notifica a fine risposta, il tocco la riapre. «Dalle app» coi dati di prova della `.6a`: una chat dei file; **tornare nell'app di prova a meta' risposta** | **C13** la notifica; **C14** «Dalle app» a risposta finita; registro | la notifica ha la frase della chat; con la pagina dietro nessun colpo di fine nel registro |
| 21–24 | **`prova` (R8) e pulizia.** `install --user 0` della `prova`, avvio a freddo, una domanda `lungo` e una `limite_breve`; `logcat` senza `FATAL`, ANR, SEC-35. Poi: copione `spento`, interruttore su «Auto», `uninstall --user 0` di `dev.pampa.pampai.debug` e `dev.pampa.pampai.prova`; rileggere le tre impostazioni annotate (devono essere uguali) | **C15** la `prova` dopo la risposta | nessun crash; il Tab come prima |

**Da tagliare per primo, se il tempo stringe:** «Dalle app», poi la `prova`, poi la seconda domanda col blocco aperto. Da
tenere sempre: il riprovo da solo con Home e «Annulla», l'interruttore col registro, «Rigenera» con la prima freccia.

**Le catture per l'analisi visiva:** C1–C15 e V1, con la sezione «Difetti visivi in tutta l'app». Se il modello per i video
non e' disponibile, V1 si guarda a fotogrammi (uno ogni 33 ms intorno a «Rigenera») e il ritardo del testo si stima dal
registro e dal video.

#### B. Emulatore (`Medium_Phone` o simile sul PC; l'avvio lo decide l'orchestratore)

Qui si cambiano le impostazioni di sistema, e alla fine si rimettono (o si butta l'emulatore). Col lucchetto comune
(`emu-lock.ps1`), `--user 0`, `debug` installata all'inizio e disinstallata prima di rilasciare il lucchetto.

1. **CPU limitata** (`-gpu host -cores 2`): il passo `lungo` del Tab; il testo non resta indietro piu' che sul Tab,
   nessun salto, `framestats` nel report.
2. **Rotazione.** Copione `limite`: ruotare a circa 60 s di conto; il conto resta e riparte dal secondo dov'era, e a zero
   riprova (e' la prova vera della rotazione; al PC c'e' `ChatPageTest.rotationOnThePageKeepsCountdown`). Poi verticale e
   orizzontale a meta' risposta e con la tastiera aperta: la lista non salta, il composer resta sopra la tastiera.
3. **Testo al 200 % e schermo grande** (`settings put system font_scale 2.0`, `wm density` piu' alta): le righe dei tasti
   vanno a capo, la barra col titolo piccolo, il chip del modello, il composer a tre righe; catture.
4. **Tema scuro di sistema** (`cmd uimode night yes`) con l'aurora al massimo: il contrasto del testo sulla bolla di vetro,
   campionando i pixel da due schermate.
5. **«Riduci animazioni»** (`settings put global animator_duration_scale 0`, piu' le altre due scale): nel registro niente
   `FrequentTick`, `ReplyReady` si'; la riga «Vibrazione mentre scrive» e' spenta e lo spiega; accendendola i tick
   tornano (al piu' 12 al secondo); il cambio di versione con le frecce e' immediato. Annotare il nome della voce nei menu
   dell'emulatore (solo come promemoria: One UI la chiama in un altro modo).
6. **Aptica di sistema spenta** (`settings put system haptic_feedback_enabled 0`): l'app non si rompe; il registro scrive lo
   stesso (l'emulatore non vibra: qui conta solo che non ci siano errori).
7. **TalkBack, se si riesce a pilotarlo** (immagine con TalkBack installato; acceso con `enabled_accessibility_services`):
   alla fine di `testo` l'annuncio «Risposta pronta.»; con `rete` la frase dell'errore; con `limite` la frase e poi «Riprovo
   da sola fra 1 minuto e 15 secondi. Puoi annullare.» una volta; la riga di stato di `limite_breve` una volta e non a ogni
   secondo; il tasto «Annulla il riprovo». Se TalkBack non si pilota, `uiautomator dump` per la semantica (le descrizioni a
   parole intere) e il parlato resta ad Alessio.
8. **Schermo diviso** con la chat non in primo piano: niente tick, niente eventi nel registro. In schermo diviso, da
   Android 10, tutte e due le app restano `RESUMED`; la regola (decisione dell'orchestratore dopo il D7 del collaudo del
   10/12, § 13) e' il **fuoco della finestra**: la chat vibra solo se e' `RESUMED` **e** la sua finestra ha il fuoco
   (`LocalWindowInfo.isWindowFocused`). Si prova cosi': PampAI sopra, Impostazioni sotto; una domanda `lungo` e subito un
   tocco sulle Impostazioni: da li' nel registro nessun `FrequentTick` e nessun `ReplyReady`. Poi un tocco di nuovo sulla
   chat a meta' di una seconda risposta `lungo`: i tick riprendono e la fine suona.
9. **Pulizia:** rimettere le impostazioni (o chiudere l'emulatore senza salvare lo stato), `uninstall --user 0`.

#### C. Per Alessio, a mano, quando vuole (3–4 minuti)

- **Sentire le vibrazioni** sul Tab con `lungo` e `limite_breve`: i tick a 84 ms sono un ritmo o un ronzio? il colpo di fine
  si distingue? i due tick dell'attesa si sentono (il secondo quando Aria riprova)? l'`Error` e il tick della partenza del
  conto si fondono in uno solo o si sentono due colpi vicini?
- **TalkBack sul Tab**: le frasi del punto B.7 dette davvero, e se «1 minuto e 15 secondi» suona bene.
- **Il nome della voce «Riduci animazioni» su One UI** (Impostazioni › Accessibilità › Miglioramenti visibilità, § 11.3):
  solo leggerlo, senza accenderla. Se e' diverso, si cambia la frase di `typingHapticsSubtitle`.

### 11.5 Le prove contro le mutazioni del revisore

Ho rifatto a mano le sei modifiche di Sonnet (M1 distacco a 100 ms, M2 `cut = false` nella pagina, M3 `immediate = false`,
M4 `STARTED` al posto di `RESUMED`, M5 finestra dei chip a 20, M6 `liveRegion` tolta) tutte insieme e ho lanciato le prove
toccate (lotto `pampai-6b1-mutazioni`): sono cadute **esattamente** le sei prove nuove, una per mutazione
(`groqPaceTicksAtFullRate`, `regenerateCutsOnThePage`, `reducedMotionOnTicksAtOnce`, `startedButNotResumedPlaysNothing`,
`longOpenChipHiddenWhileArriving`, `waitIsSpokenOnceNotEverySecond`). Poi il sorgente e' tornato com'era
(`git checkout`). M7 non e' piu' una mutazione: il codice morto e' tolto.

Due difetti veri li hanno trovati le prove nuove mentre le scrivevo, in `MessageSlot`: le lambda di `AnimatedContent`
tenevano il valore del taglio di quando la versione era nata (la prima freccia dopo «Rigenera» non avrebbe sfumato), e
due chiamate a `content` facevano ricomporre da capo la versione che esce. Tutti e due corretti (§ 11.2, Opus 3).

### 11.6 Suite completa

Lotto `pampai-6b1-giro1-finale` (gradle-slots, **PASS**, 652 s): `:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:compileProvaKotlin :app:minifyProvaWithR8
--max-workers=2 --continue`, dopo aver cancellato le tre cartelle `build/test-results/testDebugUnitTest`.

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 130 | 1021 | 0 | 0 | 0 |
| `:feature-assistant` | 54 | 332 | 0 | 0 | 0 |
| `:app` | 16 | 130 | 0 | 0 | 0 |
| **Totale** | **200** | **1483** | **0** | **0** | **0** |

Erano 1.458: **25 prove nuove** (core +4, feature +20, app +1). `:app:compileProvaKotlin` e `:app:minifyProvaWithR8`
riusciti nello stesso lotto. Guardie: Room resta a v14 (`PAMPAI_DB_VERSION = 14`, nessuno schema toccato); nel diff
nessun `engine/` (sottomodulo a `9ef28de4`), `engine.properties`, `piano.md`, `STATO.md`, manifest o permessi; i nomi dei
metodi `@Test` nuovi sono tutti sotto i 50 caratteri (il piu' lungo, `rigenera - un argomento sbagliato non parte`, ne ha 45).

### 11.7 Cosa resta aperto

- **§ 9.1.5** (la riga dei controlli porta in cima e stacca il seguito) e il titolo `None` della chat nuova: in Robolectric
  il seguito di `FluidFollowBottom` riparte dentro la misura (§ 6.4), quindi restano nel collaudo e nella richiesta P-45.
- **TalkBack**: le prove guardano la semantica (regione viva, frase ferma); cosa dice davvero TalkBack (anche alla
  comparsa del conto) si sente solo sul Tab (passo 5 e passo dell'accessibilità).
- **Il nome della voce di One UI** (§ 11.3) e la scala delle animazioni: solo sul Tab.
- **I servizi gia' al limite** (Sonnet 4) si leggono dai run salvati della conversazione aperta: valgono anche dopo un
  riavvio; una risposta fallita che non ha salvato il suo run (app chiusa a meta') non conta.
- **Il «Sì» del foglio:** la nota del giro 1 era sbagliata (la ricevuta compare anche prima della conferma). Corretto al
  giro 2, § 12.

## 12. Correzioni del giro 2

Verbali: `revisioni/F6b1-verifica2-opus.md` (**NON SI UNISCE**, 1 bloccante) e `revisioni/F6b1-verifica2-sonnet.md` (SI
UNISCE). `C/` e' `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`, `F/` e'
`feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`.

### 12.1 Il bloccante (Opus 1): il «Sì» del foglio

**Il difetto.** Il registro scrive la riga `DISPATCHED` prima di eseguire lo strumento, e la conferma del foglio sta
dentro lo strumento. Quindi la ricevuta dell'azione da confermare compariva **prima** del «Sì», con l'esito provvisorio
`UNCERTAIN`. Non si legava al «Sì» (che ancora non c'era), e quando diventava `COMPLETED` suonava di nuovo. Il «Sì» restava
in attesa e zittiva l'azione fidata dopo. Le prove non lo vedevano, perche' il finto scriveva la ricevuta solo dopo il «Sì».

**La strada scelta: le due proposte insieme.**
- `ToolReceipt.settled` (`C/receipts/OperationLedger.kt:97`, `:102`): vero solo quando l'esito c'e' (`resultJson != null`,
  cioe' la riga non e' piu' solo `DISPATCHED`). Tutte le strade che chiudono una riga (`finish`) scrivono `resultJson`.
- L'aptica guarda **solo le ricevute chiuse** (`F/chat/ChatViewModel.kt:798`): una ricevuta aperta non suona e non si lega.
- Ogni «Sì» ricorda le scritture **ancora aperte** al momento del tocco (`openWrites`, `:795`; `resolve`, `:999`): fra
  queste c'e' la sua azione, perche' la riga `DISPATCHED` nasce prima che il foglio compaia. Quando una scrittura si chiude
  per la prima volta (`bindYes`, `:692`), si lega al primo «Sì» che l'aveva fra le candidate; se nessuno l'aveva, a un «Sì»
  senza candidate (il raccoglitore non aveva ancora visto la riga aperta). Legata, non suona, qualunque sia l'esito.
- Le altre suonano quando si chiudono riuscite (`COMPLETED`/`ACCEPTED`), una volta.

**Perche' e' la piu' robusta.** Contare solo le ricevute chiuse da solo basta per l'ordine normale (una scrittura alla volta).
Legare il «Sì» alle righe aperte al momento del tocco toglie anche il caso dell'azione fidata partita dopo il «Sì»: non e'
fra le candidate, quindi non puo' rubare il legame anche se si chiude per prima. **Resta un'euristica** con due scritture
in parallelo gia' aperte prima del «Sì» (il legame puo' andare all'altra: il numero dei colpi pero' resta giusto se finiscono
tutte e due bene).

**Prove (ordine vero `DISPATCHED` → conferma → «Sì» → esito), in `ChatHapticsTest`:**
`realOrderConfirmedDoneSoundsOnce` (un colpo solo), `realOrderTrustedAfterConfirmedSounds` (la fidata dopo suona),
`realOrderConfirmedFailedKeepsTheNext` (X fallita, la fidata dopo suona), piu' `realOrderRejectedThenTrustedSounds` (un
«No» non lega niente) e `OperationLedgerTest.dispatchedReceiptIsNotSettled` (la riga `DISPATCHED` vera del registro non e'
chiusa, dopo `onOutput` si'). Le due prove del giro 1 (`yesInSheetAndReceiptSoundOnce`, `yesThenFailedActionKeepsTheNext`)
restano e passano; `trustedActionReceiptConfirmsOnce` ora usa una riga aperta vera.

### 12.2 Gli altri rilievi

| Rilievo | Cosa ho fatto | Prova |
|---|---|---|
| **Opus 2** — seconda attesa muta; tick «riprova» col primo testo | `waitTicks` (`F/chat/ChatViewModel.kt:1383`): il conto che risale e' un'attesa nuova, un tick (`:1389`; la stessa regola di `LiveQuestionFacts` e `WaitSpeech`). Il tick «Aria riprova»: a `WaitingRateLimit(…, 1)` parte un'attesa di un secondo (`engineRetryPause`, `:573`, come il `delay(1_000)` dell'engine); se lo stato e' ancora quello, la richiesta e' ripartita e il tick suona li' (`:755`); il primo stato dopo l'attesa non lo ripete | `ChatHapticsTest.secondEngineWaitTicksAgain` (3…1, 60…1, risposta: `[WaitTick, WaitTick, WaitTick, ReplyReady]`), `engineRetryTicksWhenItRestarts` |
| **Opus 3** — `limitedProviders` senza prove; limiti al minuto per sempre | `limitedByQuestion` (`:657`): raggruppa per domanda; dalla versione piu' recente che ha incontrato un limite contano tutti (cambi `RATE_LIMITED`, fallimenti per limite), dalle versioni prima solo il limite del giorno. La mappa delle risposte lette si svuota a ogni cambio di conversazione (`:651`) | `LimitedProvidersTest.siblingsCountServerSwitchDoesNot` (Groq giorno + Gemini sorella, OpenRouter `SERVER` fuori), `minuteLimitDoesNotStayForever` |
| **Opus 4** — chat nuova con lo stato saltato | `switched` (`:738`): conta anche uno stato al lavoro visto prima senza id | `ChatHapticsTest.newChatErrorWithSkippedStateVibrates` (col filo a mano: `Working` senza id, poi in un colpo id 5 e `NO_KEYS`; e la chat fallita aperta da riposo resta zitta) |
| **Opus 5** — `countdownQuestion` vecchio | la domanda sta dentro `AutoRetryCountdown` (`F/chat/AutoRetry.kt:99`, `start` `:119`): ogni `cancel()` la toglie col conto; `cancelAutoRetry` (`:496`) la legge da li' | `AutoRetryTest.retryTapLeavesNoStaleQuestion` |
| **Opus 6** — sottotitolo dell'interruttore | «Un tocco leggero mentre arriva la risposta e quando Aria aspetta un servizio.» (`F/settings/AssistantSettingsItems.kt:223`); la frase finale la decide Alessio | — |
| **Opus 7** — rotazione nella pagina | prova sulla `ChatRoute` vera con l'attivita' ricreata (Robolectric imposta `isChangingConfigurations`) | `ChatPageTest.rotationOnThePageKeepsCountdown`, `leavingThePageStopsCountdown` |
| **Sonnet 1** — attesa falsa dopo «Annulla»/Home; la frase si accorcia | nella chat la frase dei limiti brevi, di tipo non noto o di piu' servizi **non porta mai l'attesa** (`AriaFailures.text(…, inChat)`, `C/chat/AriaFailures.kt:147`; `F/chat/ChatMessages.kt:285`): il numero che scende sta solo nella riga del conto. La frase e' la stessa prima e dopo la partenza del conto. La notifica la dice ancora | `AriaFailuresTest.limitPhrasesOneNumberAndWhatToDo` |
| **Sonnet 2** — «Sono al limite Groq e Gemini» | «Groq e Gemini hanno raggiunto il limite.», e fuori dalla chat «Puoi riprovare più tardi.», mai il numero dell'ultimo (`:151`) | `AriaFailuresTest.severalLimitedOnlyWhenTrue`, `severalTriedNamesThemAll` |
| **Sonnet 3** — il perche' di «Apri le chiavi»; un verbo solo | limite del giorno: «… Puoi aspettare, o aggiungere la chiave di un altro servizio.» (`:160`); «ha raggiunto il limite» ovunque: riga di stato (`F/chat/AssistantTexts.kt:61`), notifica (`C/service/AssistantNotifications.kt:131`), tipo non noto; il limite breve dice «il limite al minuto» (vale anche per i token) | `AriaFailuresTest.dayLimitExplainsTheKeysButton`, `ChatStepsTest` |
| **Sonnet 4** — sigle per TalkBack; frase ferma che invecchia | `AriaFailures.spokenWait` (`C/chat/AriaFailures.kt:187`): «1 minuto e 15 secondi». La riga del conto non e' piu' una regione viva: la sua descrizione dice il tempo **che manca adesso**, a parole intere (`F/chat/ChatMessages.kt:454`, `:484`); l'annuncio una volta lo fa il ViewModel quando il conto comincia (`ChatViewModel.kt:537`). La riga d'attesa dell'engine ha la sua descrizione a parole intere (`AssistantTexts.spokenStatus`, `:76`; `AnswerHeader.kt:159`) | `ChatBubblesTest.autoRetrySpokenInWordsAndCancelIsClear`, `waitLineIsSpokenInWords`, `AriaFailuresTest.spokenWaitUsesWholeWords` |
| **Sonnet 5** — nessun annuncio di fine o d'errore | `ChatViewModel.announcements` (`:567`, `announcementFor` `:1399`): «Risposta pronta.» col colpo di fine, la frase della chat a un errore, poi il conto se parte. `ChatAnnouncer` (`F/chat/ChatAnnouncer.kt`, montato in `ChatRoute.kt:197`) le passa a `announceForAccessibility` solo con TalkBack acceso e la chat `RESUMED`, come l'engine | `ChatHapticsTest.talkBackHearsTheEndAndTheError`, `ChatBubblesTest.announcerSpeaksOnlyWithTalkBack` |
| **Sonnet 6** — `WaitSpeech` contro il primo valore | confronta con l'**ultimo** valore visto (`F/chat/AnswerHeader.kt:189`) | `ChatBubblesTest.secondShorterWaitIsSpokenToo` |
| **Sonnet 8** — quattro mutazioni bucate, `alternativeProvider` | N1 `AssistantTexts.limited`; N2 Gemini in `modelCost`; N3 `PENDING` in «Rigenera»; N4 attesa → errore/stop | `LimitedProvidersTest.onlyRateLimitSwitchesCount`; `ModelWordsTest.noPriceDataIsNeverFree` (caso Gemini); `ChatBubblesTest.regenerateThenFirstArrowFades` e `ChatPageTest.regenerateCutsOnThePage` (primo passo `PENDING`); `ChatHapticsTest.waitEndingInErrorOrStopNoTick`; `LimitedProvidersTest.alternativeSkipsLimitedServices` |
| **Sonnet 9** — «Usa ‹servizio›» non si collauda sul Tab | tolto dal collaudo; lo coprono le prove JVM sopra | — |
| **Sonnet 10** — documenti vecchi, `--user 0` | brief `:79–80`, `:362`, `:433`, `:435`, `:688` e report §§ 1, 2, 7.1, 7.3 (passo 5) con le frasi e i tick nuovi; `--user 0` in tutti gli `am broadcast` | — |
| **Sonnet 11** — collaudo troppo lungo | § 11.4 riscritto in due copioni (Tab ~23 min senza impostazioni di sistema; emulatore) e la parte di Alessio | — |

### 12.3 Le mutazioni, rifatte

Lotto `f6b1-giro2-mutazioni`: sei modifiche insieme (ricevute aperte contate, cioe' il difetto del bloccante; niente attesa
nuova col conto che risale; limiti al minuto per sempre; Opus 4 tolto; `isChangingConfigurations` sempre falso nella pagina;
tick di ripresa mai suonato). Sono cadute sette prove: `realOrderConfirmedDoneSoundsOnce`,
`realOrderTrustedAfterConfirmedSounds`, `secondEngineWaitTicksAgain`, `engineRetryTicksWhenItRestarts`,
`newChatErrorWithSkippedStateVibrates`, `minuteLimitDoesNotStayForever`, `rotationOnThePageKeepsCountdown`. Ogni
mutazione ne fa cadere almeno una. Poi il sorgente e' tornato com'era (`git checkout`).

### 12.4 Suite completa

Lotto `pampai-6b1-giro2-finale` (gradle-slots, **PASS**, 472 s): `:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:compileProvaKotlin :app:minifyProvaWithR8
--max-workers=2 --continue`, dopo aver cancellato le tre cartelle `build/test-results/testDebugUnitTest`.

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 130 | 1024 | 0 | 0 | 0 |
| `:feature-assistant` | 55 | 351 | 0 | 0 | 0 |
| `:app` | 16 | 130 | 0 | 0 | 0 |
| **Totale** | **201** | **1505** | **0** | **0** | **0** |

Erano 1.483: **22 prove nuove** (core +3, feature +19, app 0; `autoRetrySpokenOnceAndCancelIsClear` riscritta col nome
`autoRetrySpokenInWordsAndCancelIsClear`). `:app:compileProvaKotlin` e `:app:minifyProvaWithR8` riusciti nello stesso
lotto. Guardie: Room resta a v14 (`PAMPAI_DB_VERSION = 14`); nel diff nessun `engine/` (sottomodulo a `9ef28de4`),
`engine.properties`, `piano.md`, `STATO.md`, manifest, schema o permesso; i nomi dei metodi `@Test` nuovi stanno sotto i 50
caratteri (il piu' lungo ne ha 36).

### 12.5 Cosa resta aperto

- Il legame del «Sì» con due scritture in parallelo nello stesso giro (12.1) resta un'euristica.
- Il tick «Aria riprova» dell'engine si basa sul secondo che l'engine aspetta dopo `WaitingRateLimit(…, 1)`; se l'engine
  cambiasse quel ritmo, il tick arriverebbe un po' prima o dopo. Lo stato `Working` alla ripresa resta una richiesta possibile
  all'engine.
- Il limite del giorno dice ancora «Tornano fra circa 7 min»: e' un ordine di grandezza («circa») e non c'e' un conto sotto.
- Cosa dice davvero TalkBack, il ritmo delle vibrazioni e il nome della voce di One UI restano ad Alessio (§ 11.4 C).

## 13. Correzioni dopo il collaudo sull'emulatore

Verbale: `revisioni/F6b1-collaudo-emulatore.md` (10/12; bloccante D1, poi D2–D7). `C/` e' `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`,
`F/` e' `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`.

### 13.1 Il bloccante D1: il metodo enorme di `AssistantEngine.answer`

**Le misure, prima e dopo.** Unita' di codice dex da 16 bit (`insns size`), blocchi try (`catches`) e registri, lette sugli
APK costruiti sulla VM (debug: D8; `prova`: R8, firmata debug). Su `9765b28` le ho controllate con `dexdump -d` di
build-tools 37 (`AssistantEngine$answer$2.invokeSuspend`: `registers 899`, `insns size 197866`, `catches 1067`); le altre con
lo stesso conto letto dal formato dex (il codice della guardia, § 13.2), che da' gli stessi numeri.

| Build | `AssistantEngine$answer$2.invokeSuspend` | Il metodo piu' grande di `AssistantEngine` | Il metodo piu' grande dell'APK |
|---|---|---|---|
| `main` (`a2cd3b7`), debug | **197.610** unita', 1.067 catch, 899 registri | lui | lui |
| `main` (`a2cd3b7`), `prova` R8 | **81.176** unita', 1.035 catch, 956 registri | lui | lui |
| ramo prima (`9765b28`), debug | **197.866** unita', 1.067 catch, 899 registri | lui | lui |
| ramo prima (`9765b28`), `prova` R8 | **82.670** unita', 1.043 catch, 942 registri | lui | lui |
| ramo dopo, debug | 498 unita', 10 catch, 18 registri | `prepareHistory`, **3.446** unita' (59 registri) | `FPREngine.<clinit>` di BouncyCastle, 28.949 |
| ramo dopo, `prova` R8 | 532 unita', 15 catch, 23 registri | `runQuick`, **3.420** unita' | `AiOrchestrator.askInternal` dell'engine, 11.044 |

Quindi il problema c'era gia' su `main` (la `.6b1` aggiungeva solo ~250 unita'), e anche la `prova` con R8 restava sopra le
65.535 unita': **sarebbe caduta anche lei**. Nel bytecode JVM lo stesso metodo pesava gia' circa 49 KB, vicino al limite di
64 KB oltre il quale Kotlin non compila piu'. Dopo la correzione tutti i metodi di `AssistantEngine` insieme fanno 46.646
unita' nella `debug`: meno di un quarto del solo `answer` di prima. Nessun altro metodo dell'APK supera 60.000 unita' (prima
e dopo): i piu' grandi dopo `answer` erano e restano i `<clinit>` delle tabelle di BouncyCastle (28.949, 19.006, 16.410) e,
fra quelli di PampAI, `ResearchRunner.runTranche` (11.280 nella debug, 6.328 nella `prova`).

**Perche' era cosi' grande.** `answer` era un `coroutineScope { … }` di circa 550 righe: Kotlin lo compila in un solo
`invokeSuspend` con la macchina a stati della coroutine. Circa 120 variabili locali restavano vive attraverso decine di
punti di sospensione, e a ogni punto la macchina le salva tutte nella continuazione e le rilegge dopo: il codice cresce
come *variabili × sospensioni*. In piu' il `finally` si copia a ogni uscita, e D8 in debug tiene ogni variabile nel suo
registro (899: oltre i 256 che le istruzioni corte sanno indirizzare, quindi `move/16` intorno a quasi ogni istruzione).
L'abort di ART («Unexpected instruction: unused-eb» sul `finally` dopo il `catch (AssistantFailure)`) e' l'interprete che
arriva a un indirizzo che non e' l'inizio di un'istruzione, nel gestore d'eccezione di un metodo oltre le 65.535 unita':
la strada dei 401 e dei 429. Il dettaglio dentro ART non l'ho cercato: spezzare il metodo toglie la condizione.

**Come l'ho spezzato** (`C/runtime/AssistantEngine.kt`). Lo stato che piu' fasi o i rami d'errore devono vedere (la domanda,
il turno, il salvataggio del parziale, la conversazione usata, il contesto degli strumenti, `turnBase`, la privacy…) sta in
`AnswerRun` (`:312`), che prende il posto delle variabili locali; tre piccole classi portano il risultato di una fase alla
dopo (`BegunTurn`, `TurnHistory`, `TurnTools`, `PreparedAsk`). Le funzioni, nell'ordine in cui girano:

| Funzione | Cosa fa (righe di prima) | Unita' (debug) |
|---|---|---:|
| `answer` (`:397`) | solo il `try`, i tre `catch` e il `finally` | 498 |
| `answerTurn` (`:419`) | le fasi una dopo l'altra, il kill switch, il comando rapido, la chiamata all'orchestratore, i controlli dopo lo stream | 2.776 |
| `beginTurn` (`:485`) | guardie, conversazione, turno, provenienza `share`, ricevute, domanda di «Rigenera» | 2.382 |
| `launchPartialSaver` (`:540`) | il parziale su disco ogni 300 ms | 28 (+ la sua lambda) |
| `answerResearch` (`:558`) | la ricerca nelle fonti | 1.482 |
| `prepareHistory` (`:591`) | privacy del turno, servizi, storia in memoria o da Room, immagini dell'aiuto visivo | 3.446 |
| `prepareTools` (`:660`) | conversazione su disco, guardia della condivisione, `PampaiToolContext`, plugin | 2.050 |
| `prepareAsk` (`:725`) | ricordi, prompt, pre-router, ragionamento, orchestratore | 3.218 |
| `askInput` (`:826`) | l'`AskInput` coi ganci delle ricevute | 237 |
| `commitTurn` (`:883`) | il salvataggio in Room dentro `turnPrivacy.commit` | 962 (la lambda) |
| `finishTurn` (`:937`) | avvisi, anello, cache, `Done`, dopo-turno, titolo | 2.050 |
| `onAnswerCancelled` / `onAnswerFailure` / `onAnswerError` (`:1042`, `:1093`, `:1110`) | i tre rami d'errore | 836 / 570 / 438 |

Il numero che ottengo, **3.446 unita'** per il metodo piu' grande, e' molto sotto le 30.000 chieste perche' il costo non era
lineare: ogni fase ha 10–40 variabili e pochi punti di sospensione, e il prodotto sparisce.

**Il comportamento non cambia.** Ho spostato le righe com'erano, nello stesso ordine: le stesse letture e scritture su disco,
gli stessi stati pubblicati, le stesse condizioni (la cortina della privacy e' un solo getter, `AnswerRun.fenced`, con la
stessa espressione che prima stava ripetuta nei quattro posti). Le eccezioni passano dagli stessi tre `catch` e dallo stesso
`finally`; il `return@coroutineScope` di prima e' il `return` delle fasi, sempre dentro il `try`. **Nessuna prova di
`core-assistant` e' stata toccata**, e passano tutte (§ 13.5).

### 13.2 La guardia: `verificaMetodiDex<Variante>`

In `app/build.gradle` (in fondo): dopo ogni `assemble<Variante>`, `install<Variante>` e `bundle<Variante>` (debug, `prova`,
release) il compito `verificaMetodiDex<Variante>` apre l'APK, legge i `classes*.dex` direttamente dal formato (classe
`DexMethodSizes`, Groovy senza strumenti esterni: va uguale su Windows e sulla VM), scrive i 15 metodi piu' grandi (e i piu'
grandi di PampAI) in `app/build/reports/dex-metodi/<variante>.txt` e **ferma la build** con due soglie: **60.000 unita'** per
tutto l'APK, librerie comprese (`-Ppampai.dexMethodLimit=<unita'>`), e **20.000 unita'** solo per i metodi delle classi
`Ldev/pampa/` (`-Ppampai.dexMethodLimitApp=<unita'>`). Si lancia anche da solo:

```
./gradlew :app:verificaMetodiDexDebug
```

Provata tutte e due le strade: nel lotto `pampai-6b1-d1-dopo-apk` passa (debug 28.949, `prova` 11.044, sotto 60.000); nel
lotto `pampai-6b1-d1-guardia-rossa` con `-Ppampai.dexMethodLimit=20000` cade con «28,949 unita' … FPREngine.<clinit> …
supera 20000 unita' di codice … spezzalo in funzioni piu' piccole». Costa pochi secondi. Non gira nella suite delle prove
(`testDebugUnitTest` non costruisce l'APK): gira con `assemble`, `install` e `bundle` di ogni variante. **Non** gira se un APK
si installa a mano con `adb install` dalla cartella `outputs`: dopo una guardia rossa l'APK e' gia' in `outputs/apk/<variante>/`
e non va installato (R2 del verbale di verifica).

### 13.3 Gli altri difetti (D2–D7)

| Difetto | Cosa ho fatto | Prova |
|---|---|---|
| **D2** — il chip del modello a capo a meta' parola | `AssistantModelControl` (`F/chat/AssistantControls.kt:34`): due righe solo se si va a capo fra parole intere; se una parola non ci sta (`breaksInsideWord`, `:46`, `:50`: una riga che non finisce con uno spazio o un trattino), una riga sola con l'ellissi. TalkBack sente sempre il nome intero («Modello: …») | `LargeTextFixesTest.wordBreakRule`, `modelChipNeverBreaksInsideWord` (72 dp al 200 %), `modelChipWrapsAtWholeWords` |
| **D3** — «No, grazie» tagliato a «No,» | `FluidModelTipCard` dell'engine ha i tasti in una `Row`: non potendo toccare `engine/`, `ModelTip` usa `ModelTipCard` (`F/chat/ModelTip.kt:75`), la stessa scheda (icona, frasi, tasti, vetro, regione viva) con i tasti in una `FlowRow` (`:95`): a testo normale stanno sulla stessa riga come prima, al 200 % il secondo va sotto, intero. I tasti sono `TipAction` (`:114`), come `FluidPillAction` ma con la pillola alta **almeno** 32 dp: quella dell'engine, alta 32 dp fissi, al 200 % tagliava la parola di 1 dp in altezza | `LargeTextFixesTest.tipButtonsWrapAndStayWhole` (una riga, tutte le lettere, niente taglio in altezza); `ModelTipTest.cardButtonsChooseAndDismiss` passa invariata |
| **D4** — il primo suggerimento e il saluto tagliati | `EmptyGreeting` (`F/chat/ChatMessages.kt:102`): l'altezza della lista e' il **minimo** (uno `Spacer` con `fillParentMaxHeight` e il saluto al centro dello stesso `Box`), non una misura fissa: se il contenuto non ci sta la riga cresce e la lista scorre; quando ci sta, il saluto e' al centro come prima | `LargeTextFixesTest.emptyGreetingGrowsInsteadOfCutting` (lista di 320 dp al 200 %: «Aria» intero, il primo suggerimento intero scorrendo) |
| **D5** — la tabella non sfuma | dipende dall'engine: in `FluidMarkdown.kt` (`MarkdownBlocks` → `FluidMarkdownBlock`) il ramo `FluidMdBlock.Table -> MarkdownTable(block, style, onLinkClick)` non riceve il `RevealMode`, quindi la tabella compare nitida mentre il testo prima sfuma ancora. **Nota per l'engine** (§ 13.4); `engine/` non toccato | — |
| **D6** — la riga dei passi dice «16 s» | in `AnswerHeader` (`F/chat/AnswerHeader.kt:145`) la descrizione a parole intere (`AssistantTexts.spokenStatus`) vale per tutte e due le righe: sulla riga dei passi va in testa all'`headerModifier` (`:172`), quindi prende il posto della frase dell'engine («…riprovo fra 16 secondi») | `ChatBubblesTest.waitStepsLineIsSpokenInWords` |
| **D7** — in schermo diviso la chat vibra | decisione dell'orchestratore: `ReplyHaptics` (`F/chat/ReplyHaptics.kt:73`, `:83`) suona i colpi degli eventi e i tick solo se la chat e' `RESUMED` **e** la sua finestra ha il fuoco (`LocalWindowInfo.current.isWindowFocused`, letto al momento di suonare; e' la regola della notifica dell'engine, `FluidNotification`). Passo B8 del § 11.4 aggiornato | `ReplyHapticsTest.unfocusedWindowPlaysNothing` (niente tick, niente `ReplyReady`, `Error`, `WaitTick`), `focusBackMidAnswerTicksAgain` |

`ReplyHapticsTest.mount` ha un parametro in piu' (`window`, nullo di serie: le prove di prima usano la finestra vera di
Robolectric, a fuoco, e passano invariate). `LargeTextFixesTest` misura il testo con la grafica nativa di Robolectric.

### 13.4 Note per l'engine

- **D5:** `FluidMarkdown.kt`, `FluidMarkdownBlock`: passare `reveal` anche a `MarkdownTable` e far sfumare la tabella come
  un paragrafo nuovo (oppure tenerla nascosta finche' i blocchi prima non sono comparsi).
- **D3:** `FluidModelTipCard`: la `Row` dei due tasti diventi una `FlowRow`, e in `FluidPillAction` `height(32.dp)` diventi
  `heightIn(min = 32.dp)`; allora `ModelTipCard` e `TipAction` di PampAI si tolgono.

### 13.5 Le mutazioni

Lotto `pampai-6b1-emu-mutazioni`: cinque modifiche insieme, una per difetto (i tasti di nuovo in una `Row`; il chip mai su
una riga; il saluto di nuovo ad altezza fissa; la riga dei passi senza la descrizione a parole; niente fuoco della
finestra). Sono cadute `modelChipNeverBreaksInsideWord`, `tipButtonsWrapAndStayWhole`, `waitStepsLineIsSpokenInWords`,
`unfocusedWindowPlaysNothing` e `focusBackMidAnswerTicksAgain`; **non** `emptyGreetingGrowsInsteadOfCutting`: con l'altezza
fissa la colonna del saluto non sborda, schiaccia gli ultimi figli, quindi i confini del chip restavano «interi». Ho reso la
prova piu' severa (il testo del titolo e del suggerimento non deve essere tagliato in altezza) e nel lotto
`pampai-6b1-emu-mutazioni2` cade anche lei. Poi i file sono tornati com'erano (copia da parte, non `git checkout`: le
correzioni non erano ancora nel commit) e `LargeTextFixesTest` passa (lotto `pampai-6b1-emu-mirate3`, 5 su 5).

Per D1 la mutazione non serve: il collaudo sull'emulatore e' la prova, e le misure del § 13.1 dicono che la condizione non
c'e' piu'. Le prove di `AssistantEngine` (e di tutto `core-assistant`) sono quelle di prima, non toccate, e passano.

### 13.6 Suite completa

Lotto `pampai-6b1-emu-finale` (gradle-slots, **PASS**, 530 s): `:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:compileProvaKotlin :app:minifyProvaWithR8
--max-workers=2 --continue`, dopo aver cancellato le tre cartelle `build/test-results/testDebugUnitTest`.

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 130 | 1024 | 0 | 0 | 0 |
| `:feature-assistant` | 56 | 359 | 0 | 0 | 0 |
| `:app` | 16 | 130 | 0 | 0 | 0 |
| **Totale** | **202** | **1513** | **0** | **0** | **0** |

Erano 1.505: **8 prove nuove**, tutte in `feature-assistant` (`LargeTextFixesTest` 5, `ReplyHapticsTest` +2,
`ChatBubblesTest` +1). `core-assistant` ha le stesse 1.024 prove di prima, nessuna modificata. `:app:compileProvaKotlin` e
`:app:minifyProvaWithR8` riusciti nello stesso lotto. Nel primo giro della suite (`pampai-6b1-emu-suite`)
`FromAppsSearchUiTest.showAllBringsBackWholePage` era caduta una volta su «1 risultato non si vede»: «Dalle app» non e'
toccata da queste correzioni, la stessa prima meta' passa in `enterKeepsResultsWithShowAll`, e rilanciata da sola (lotto
`pampai-6b1-emu-mirate`, 22 su 22) e nella suite finale passa: e' una prova instabile (l'indice di ricerca vivo), da
tenere d'occhio.

Guardie: Room resta a v14 (`PAMPAI_DB_VERSION = 14`); nel diff nessun `engine/` (sottomodulo a `9ef28de4`, albero pulito),
`engine.properties`, `piano.md`, `STATO.md`, manifest, schema o permesso; i nomi dei metodi `@Test` nuovi stanno sotto i
50 caratteri (il piu' lungo, `emptyGreetingGrowsInsteadOfCutting`, ne ha 34).

### 13.7 Cosa resta

- **Sull'emulatore, dopo D1:** rifare B2 (la rotazione del conto a circa 60 s col copione `limite`, e il riprovo a zero) e
  la parte di B7 sul conto («Riprovo da sola fra 1 minuto e 15 secondi. Puoi annullare.», «Annulla il riprovo»); poi
  `limite_giorno` e `chiave`, che prima cadevano. Il passo B8 col fuoco della finestra (§ 11.4 B8 aggiornato). Al 200 %
  (B3) il chip, il consiglio e la chat vuota.
- **Sul Tab (§ 11.4 A):** i passi del riprovo da solo e degli errori, che senza D1 sarebbero caduti.
- **Per l'engine:** le due note del § 13.4 (la tabella che non sfuma, i tasti del consiglio).
- **Il fuoco della finestra** si perde anche con la tendina delle notifiche abbassata o con un dialogo di sistema sopra la
  chat (un permesso): in quei momenti la risposta che arriva non vibra. E' coerente con la regola decisa. I fogli e i
  pop-up di PampAI (`FluidGlassModalPortal`) stanno nella stessa finestra della chat e non cambiano niente.

### 13.8 Le tre rifiniture del verbale di verifica (R1, R2, R3)

Verbale: `revisioni/F6b1-verifica-crash-opus.md`. **R1:** `AnswerFailureBranchesTest` (4 prove, `core-assistant`) passa da `AssistantEngine.execute` vero: 429 (`RATE_LIMITED`, `LIMIT_SHORT`, riga `failed` con codice 429), 401 (`UNAUTHORIZED`, `KEY_REFUSED`, riga con codice 401), errore generico (`UNKNOWN`, stato `Failed`, messaggio `FAILED`), risposta fermata a meta' (stato `Cancelled` col parziale, messaggio `CANCELLED`, riga `cancelled`); `src/main` non toccato. **R2:** la guardia e' attaccata anche a `install<Variante>` e `bundle<Variante>` (§ 13.2 corretto). **R3:** seconda soglia di 20.000 unita' per le classi `Ldev/pampa/` (`-Ppampai.dexMethodLimitApp`), `tasks.named(Spec)` al posto di `tasks.matching`; provata con soglia 5.000: cade su `ResearchRunner.runTranche` (11.280). Suite (lotto `pampai-6b1-r123-suite`, PASS, con `assembleDebug`): 1.517 prove, 0 fallite (1.028 + 359 + 130; erano 1.513, +4 nuove); il piu' grande di PampAI oggi e' `runTranche`, 11.280 < 20.000.

## 14. Correzioni dopo il collaudo sul Tab S9

Verbali: `revisioni/F6b1-qa-tabs9.md` e `revisioni/F6b1-qa-tabs9-visivo.md` (tabella finale, righe 1–8 e 19, e il paragrafo
«I tick per carattere»). Ogni punto ha una prova nuova. Per controllare che le prove cadano senza le correzioni ho fatto un
giro con le correzioni tolte (lotto `pampai-6b1-tabs9-mut2`): **11 prove su 12 cadono**. Quella che non cade e' la prova
sulla pagina del punto 2 (vedi sotto).

### 14.1 Punto per punto

**1 · La riga di stato vuota al cambio di fase (riga 1).**
- *Causa:* e' dell'engine. L'intestazione chiusa di `FluidAssistantReasoning` (`StatusContent` → `ArrivingLine`,
  `FluidAssistantStatusRow.kt`) mette il testo in `key(text)` e lo fa arrivare con `animateFirst = true` e
  `FluidTextArrival.Lines`. A ogni frase nuova il testo vecchio sparisce nello stesso fotogramma e il nuovo parte invisibile:
  per circa 250–380 ms si vedono la Perla, l'icona e la freccia senza parole. La freccia salta perche' segue la larghezza
  del testo nuovo, che c'e' gia' nella misura ma non si vede ancora. L'icona che lampeggia (da ✦ alla lente e ritorno) e'
  un passo vero ma brevissimo: `Classifying` («Cerco lo strumento giusto») dura circa 100 ms fra due passi di pensiero.
- **Si svuotava anche a ogni secondo del conto.** Durante `WaitingRateLimit` il passo resta lo stesso ma la frase cambia
  ogni secondo («… riprovo fra 19 s», «18 s»…), e ogni cambio ricrea il testo da vuoto. La prova senza correzione lo
  misura: al primo fotogramma dopo il passaggio a 19 s la riga ha 966 pixel di testo su 7.884. Nelle catture ferme (C5)
  il testo si vedeva perche' a meta' secondo e' gia' arrivato.
- *Correzione* (`AnswerHeader.kt`): la riga dei passi mentre Aria lavora (`WorkingSteps`, nuovo) gira con il moto ridotto
  solo per sé (`LocalFluidMotionPolicy` con `durationScale = 0`). Il testo cambia di colpo, mai un vuoto. In cambio si
  perdono l'apertura animata della sequenza mentre Aria lavora e la pulsazione del glifo di pensiero; la Perla accanto
  resta animata. In più `rememberSteadySteps`: un passo **nuovo** (un altro tipo, un'altra icona o un'altra app) arriva
  alla riga solo se resta almeno `StepSettleMillis` (120 ms). Lo stesso passo con parole nuove (il conto), il primo passo
  e la lista vuota passano subito.
- *Prove* (`StatusRowTest`, Robolectric, grafica nativa: la finestra si disegna su una bitmap e si contano i pixel del
  testo): `countdownRowNeverEmptiesEachSecond` (l'orologio avanza di 1 s cinque volte, controllo a ogni fotogramma),
  `phaseChangeKeepsWords`, `stepOfAnInstantDoesNotFlash`, `steadyStepsRule`.

**2 · L'ultima fila di tasti sotto il campo (riga 2).**
- *Causa:* il padding in fondo alla lista e' giusto (composer misurato, barra, 28 dp, tastiera come ultimo item): una
  pagina aperta su quella risposta e' in fondo. Il problema e' il seguito. In `FluidFollowRule.decide` (engine), mentre la
  lista scorre (`scrolling`) il seguito diventa «a meno di 48 dp dal fondo», **anche quando a scorrere e' l'engine stesso**
  (il salto animato in fondo dopo l'invio, o quando l'ultimo item esce di vista). Se in quei 300–400 ms la risposta cresce
  di piu' di 48 dp, il seguito si spegne da solo. A scorrimento finito nessuno lo riaccende, perche' per la regola «non si
  segue» finche' non si torna in fondo col dito. La frase d'errore con due file di tasti cresce di circa 110 dp; con una
  fila circa 60 dp, al limite. Questa causa l'ho **dedotta dal codice dell'engine** e non l'ho vista succedere: in
  Robolectric la pagina vera non si lascia guidare in quel punto (§ 9.1).
- *Correzione* (ripiego di PampAI, `ChatFollowRepair.kt`, nuovo, montato accanto a `FluidFollowBottom` in `ChatRoute`):
  `FollowRepairRule` guarda il seguito a ogni misura della lista. Se si spegne **senza un dito** (nessun `DragInteraction`
  dalla lista), a scorrimento finito lo riaccende e torna in fondo (`jumpToEnd`). Un trascinamento vero lo lascia spento
  finche' non si torna in fondo o non si manda una domanda. Una posizione salvata (il ritorno dalle impostazioni a meta'
  lettura) non si tocca: il ripiego agisce solo su un seguito che ha visto acceso.
- *Prove* (`ChatPageTest`): `followLostByEngineScrollIsRestored` e' pura: mostra la regola dell'engine che spegne il
  seguito e il ripiego che lo riaccende solo senza dito. `oneRowOfFailureButtonsAboveField` e
  `twoRowsOfFailureButtonsAboveField` montano la pagina vera: una risposta che fallisce in fondo, con una e con due file,
  e il bordo basso di «Dettagli» deve stare sopra il bordo alto del campo. **Queste due passano anche senza il ripiego**:
  la pagina deve partire corta (con la lista lunga il salto in fondo cade dentro la misura, `performMeasureAndLayout called
  during measure layout`), e cosi' non si riproduce la crescita durante il salto animato dopo l'invio. Restano come
  guardia del fondo. **Da ricontrollare sul Tab** (C9, C10, C12).
- **Giro 2:** questa causa era sbagliata e il ripiego rompeva la DC-1 (chi risaliva col dito dal fondo, o senza dito,
  veniva riportato giu'). `ChatFollowRepair.kt` e' tolto; la causa vera e la regola nuova sono nel § 15.1.

**3 · La frase del limite del giorno che cambia da sola (riga 3).**
- *Causa:* `FailureDetail`/`FailureJson` non salvavano l'attesa. Da salvata `AriaFailures.classify(kind, detail)` dava
  `retryAfterSec = null` e la frase diventava «Tornano più tardi, di solito domani.».
- *Correzione:* `FailureDetail.retryAtMillis` e `FailureJson.retryAtMillis`, facoltativi, cioe' l'**istante** in cui le
  domande tornano. Si calcola in `AssistantEngine.onAnswerFailure` con l'ora del fallimento piu' l'attesa del servizio.
  E' JSON dentro `groupsJson`, quindi Room resta alla v14. `AriaFailure.retryAtMillis` lo porta;
  `AriaFailures.text(…, nowMillis)` conta dall'istante e dà «Tornano fra circa N min.», o «Dovrebbero essere già
  tornate.» se l'istante e' passato. Senza istante (righe vecchie) resta la frase senza tempo; la notifica, senza
  `nowMillis`, resta com'era. Da viva l'istante e' quello del run appena c'e', e prima l'ora in cui la chat ha visto il
  fallimento piu' l'attesa (`ariaFailureOf`). La frase si rinnova ogni minuto mentre e' a schermo (`rememberWallMinute`,
  `FailureActions.kt`).
- *Prove:* `AriaFailuresTest.dayReturnCountsFromInstant` (viva = salvata, scende coi minuti, istante passato, istante
  sconosciuto); `FailureReturnTimeTest` (repository su Room in memoria): `returnInstantSurvivesSaveAndReload` e
  `oldFailureJsonWithoutInstantReads`, che legge un JSON vecchio senza il campo.

**4 · «Annulla» che scappa (riga 4).**
- *Causa:* nella `FlowRow` di `FailureActionRow` il conto e' un `Text` largo quanto la sua frase: «Riprovo fra 1 min 14 s»
  e' piu' largo di «Riprovo fra 38 s», e «Annulla» lo segue.
- *Correzione* (`ChatMessages.kt`): cifre tabulari (`fontFeatureSettings = "tnum"`) e `widthIn(min = …)` pari alla
  frase piu' larga da 1 a 90 s (`AutoRetryPolicy.MAX_SEC`), misurata una volta con lo stile e la densita' del momento
  (segue il testo grande).
- *Prova:* `FailureRowsTest.cancelStaysPutWhileCountdownFalls`: la x di «Annulla» e' la stessa a 74, 38, 90 e 1 s.

**5 · Il consiglio sotto ogni risposta (riga 5).**
- *Cause, due:*
  1. La card era legata all'**ultima risposta** (`modelTipMessageId`) e, una volta comparsa, restava per tutta la visita
     (`tipHere`): passava sotto ogni risposta nuova (C13 → C13b).
  2. Al riavvio `tipShown` poteva tornare falso. L'unico altro scrittore della scelta, `FreeOnlyStartupStep`, leggeva
     `settings.current()` **prima** di caricare il catalogo di OpenRouter (rete, anche lento) e poi riscriveva quella
     copia vecchia con `setModelStyle`. Se intanto la chat aveva segnato `tipShown = true`, la scrittura lo cancellava, e
     dopo un riavvio (C8b) il consiglio tornava. In più la scrittura di `tipShown` stava in `viewModelScope`, e una chat
     chiusa subito dopo poteva fermarla.
- *Correzione:* `ChatViewModel.tipAnchor` (al posto di `tipHere`) tiene la risposta sotto cui il consiglio e' comparso;
  `onModelTipShown(messageId)`; `modelTipTarget(show, anchor, messages, live)` (`ChatMessages.kt`) lo lascia li' finche'
  non si tocca un suo tasto o non si chiude la chat. La scrittura di `tipShown` e' `NonCancellable` e lascia una riga nel
  log se fallisce. `FreeOnlyStartupStep` rilegge la scelta subito prima di scriverla.
- *Prove:* `ModelTipTest.tipStaysUnderItsAnswerNotTheNext` (due risposte di fila dopo la prima),
  `ModelTipTest.tipGoneAfterRestartOnSameStore` (un ViewModel nuovo sullo stesso archivio: `ChatVmFixture` ora rilegge
  quello che `setModelStyle` scrive), `FreeOnlyStartupStepTest.tipShownKeptWhileCatalogueLoads`.

**6 · «Ci ho lavorato meno di un secondo» senza niente da raccontare (riga 6).**
- *Causa:* `ChatSteps.fromRun` dava a ogni risposta del solo modello un passo di pensiero inventato («Frullo le idee…»).
  Il run non salva il ragionamento, e `runHasSteps` e' vero appena c'e' un modello. Cosi' ogni risposta aveva «Ci ho
  lavorato…»: dopo «Riprova», dopo i 75 s del riprovo da solo, su una risposta fallita.
- *Correzione:* `fromRun` da' passi solo per gli strumenti; senza strumenti il posto resta vuoto (§ 4.2).
  `ChatStepsTest.savedRunRebuildsTheSameSteps` e' aggiornata: prima chiedeva il passo inventato.
- *Prova:* `ChatStepsTest.noWorkedBlockWithoutTools` (risposta salvata senza strumenti e risposta dopo il riprovo da solo:
  niente blocco; con uno strumento il blocco c'e').

**7 · Il passo finito al presente (riga 7).**
- *Causa:* l'engine ha una sola forma delle frasi, al presente (`AiStatusPhrases`), e nessuna forma «fatta». I passi di
  pensiero finiscono con «…» e nella sequenza aperta si disegnano senza icona (`StepItem`, ramo senza riassunto).
- *Correzione:* `ChatSteps.done(step)` per i passi di una risposta finita: toglie i puntini finali, e un passo di pensiero
  senza riassunto diventa un passo con il glifo (`IconThinking`, come gli altri passi senza app). Dopo il punto 6 una
  risposta salvata ha solo passi di strumenti, che non hanno puntini; `done` resta la regola per qualunque passo finito.
- *Prova:* `ChatStepsTest.finishedStepsReadAsDone`.

**8 · Solo da capire: la striscia di lista fra il campo e la tastiera (riga 8).**
- *Causa:* e' **nuova della .6b1**. Su `main` la `LazyColumn` aveva un `padding(bottom = …)` sul `modifier`: il suo
  riquadro finiva sopra il composer, e niente della lista si disegnava piu' in basso. Nella `.6b1` la lista e' quella di
  `FluidScreen`: va fino in fondo allo schermo, col margine come `contentPadding`, perche' il composer deve rifrangerla.
  Il composer nell'`overlay` ha intorno alla capsula il suo margine trasparente (`padding(vertical = 8.dp)`, dentro
  `imePadding()`). Con la tastiera alzata quegli 8 dp sotto la capsula lasciano vedere la lista, nitida, appena sopra la
  tastiera. L'ancoraggio e lo stesso `imePadding` c'erano anche su `main`; quello che cambia e' la lista che ora passa
  sotto.
- *Non corretta:* toglierla in modo pulito vuol dire leggere la tastiera in composizione (vietato dal § 1.4 e da
  `ChatPageTest`), oppure riempire il margine sotto la capsula solo con la tastiera alzata, oppure registrare il campo come
  bordo in basso della schermata (`RegisterFluidScreenBottomEdge`, interno all'engine). → **`.6c`**, col campo nuovo
  (`fluidAssistantField`): il campo appoggiato sulla tastiera, senza margine trasparente sotto, o il bordo in basso
  dell'engine reso pubblico.

**19 · La Perla 7 dp più in alto.**
- *Causa:* nella `Row` con `Alignment.Top` la Perla aveva solo `padding(top = 2.dp)`, mentre l'intestazione dei passi e'
  alta 40 dp col contenuto al centro: il centro della Perla stava a 14 dp, quello della riga a 20 dp.
- *Correzione:* la Perla e il testo della riga senza passi stanno in un `Box` alto almeno 40 dp, centrati.
- *Prova:* `StatusRowTest.pearlCentredOnStatusRow` (con i passi e col testo solo).

**Tick · Le risposte corte senza tick.**
- *Causa:* `ChatViewModel.answeringText` dava il testo solo per `Answering` e null per `Done`. Una risposta corta arrivata
  in un pezzo solo, con `Done` subito dopo, faceva `ReplyTicker.reset()` prima che passassero i 250 ms dell'arrivo, e i
  suoi tick dovuti andavano persi.
- *Correzione:* `replyTextOf(state)` (`ReplyHaptics.kt`) da' anche il testo finale di `Done`. I caratteri visibili non
  ancora contati sono tick dovuti come gli altri: stesso `lagMillis`, stesso tetto di uno ogni 84 ms, i dovuti in piu' si
  perdono, stop entro mezzo secondo. Lo stop dei dovuti arriva con la domanda dopo, un errore o uno stop. Se il testo
  finale non continua l'ultimo pezzo (ripulito), `ReplyTicker.onText` conta solo i caratteri visibili in piu', mai quelli
  gia' contati.
- *Prove:* `ReplyTickerTest.shortAnswerWithDoneStillTicks` e `finalTextCountsOnlyNewChars`;
  `ReplyHapticsTest.shortReplyWithDoneTicks` (interruttore acceso, i testi passano da `replyTextOf` come nel ViewModel).

### 14.2 Note per l'engine

1. **`FluidAssistantReasoning` / `FluidAssistantStatusRow`** (`StatusContent`, `ArrivingLine`): con `working = true` la
   riga chiusa non dovrebbe mai restare senza parole. Basterebbe tenere la frase vecchia finche' la nuova non e' disegnata
   (una dissolvenza incrociata, o la nuova che compare subito quando e' lo stesso passo con parole nuove), invece di
   `key(text)` con l'arrivo da vuoto. Allora PampAI toglie `WorkingSteps` (il moto ridotto locale) e torna ad avere
   l'apertura animata e la pulsazione del glifo.
2. **`FluidFollowBottom`, lo scorrimento animato in fondo (`toEnd`)** — *corretta nel giro 2 (§ 15.1): la causa scritta qui
   prima era sbagliata.* `toEnd` gira dentro la `collect` e fa `animateScrollBy(distanza)` con la distanza **dell'inizio**.
   Se intanto la risposta cresce (lo slot delle azioni, una o due file di tasti), quella crescita resta fuori dalla corsa;
   finita la corsa `lastDistance = list.distanceToEnd()` prende il residuo come nuova base, quindi al campione dopo `grew` e'
   falso e il seguito, **ancora acceso**, non fa niente: la lista resta sopra il fondo di quel residuo (110 dp nella prova)
   finche' la risposta non cresce di nuovo. Il seguito non si spegne affatto: mentre `toEnd` scorre, `decide` non riceve
   campioni. Basterebbe, finito `toEnd`, ricontrollare la distanza e ripartire (o inseguire la crescita durante la corsa,
   come fa `ChaseGrowth`), senza prendere il residuo come base. Allora PampAI toglie la sua regola a lista ferma
   (`ChatFollow.kt`). Serve una prova dell'engine con una crescita durante `toEnd` (richiesta di prova P-45).
   Due cose vicine, viste nel giro 2: (a) uno scorrimento che non passa da `scroll {}` (`dispatchRawDelta`) o che finisce
   nello stesso fotogramma (`scrollToItem` dell'azione «scorri all'elemento» di TalkBack) l'engine lo vede a lista ferma
   col seguito acceso: la distanza cresciuta e' presa per crescita (`ChaseGrowth`) e l'ultimo item uscito di vista per un
   item lontano (`ScrollToEnd`), e la lista torna in fondo. La rotella, il trackpad, le azioni avanti/indietro e il focus di
   TalkBack, la tastiera e il tocco sul titolo invece passano da `scroll {}` e spengono il seguito. L'engine dovrebbe
   distinguere lo spostamento della posizione (l'indice e lo scarto del primo item) dalla crescita del contenuto. (b) un
   dito che passa i 48 dp nello stesso fotogramma in cui si alza ha lo stesso esito (caso raro).
3. **`AiStatusPhrases`**: una forma «fatta» delle frasi per le risposte finite («Ho cercato gli strumenti», «Ho letto il
   meteo»), e un'icona per i passi di pensiero senza riassunto nella sequenza aperta. Oggi PampAI toglie solo i puntini
   (`ChatSteps.done`).
4. **Il bordo in basso della schermata** (`RegisterFluidScreenBottomEdge`) pubblico per un controllo dell'`overlay` che
   non e' una `FluidFloatingCapsule`: e' una delle strade per la striscia sopra la tastiera (punto 8).

### 14.3 Suite completa

Lotto `pampai-6b1-tabs9-suite` (gradle-slots, **PASS**, 300 s): `:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug --max-workers=2
--continue`, dopo aver cancellato le tre cartelle dei risultati.

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 132 | 1032 | 0 | 0 | 0 |
| `:feature-assistant` | 58 | 375 | 0 | 0 | 0 |
| `:app` | 16 | 130 | 0 | 0 | 0 |
| **Totale** | **206** | **1537** | **0** | **0** | **0** |

Erano 1.517: **20 prove nuove**. In `core-assistant` 4: `AriaFailuresTest` +1, `FreeOnlyStartupStepTest` +1,
`FailureReturnTimeTest` 2. In `feature-assistant` 16: `StatusRowTest` 5, `ChatPageTest` +3, `ModelTipTest` +2,
`ChatStepsTest` +2, `ReplyTickerTest` +2, `FailureRowsTest` 1, `ReplyHapticsTest` +1. Due prove gia' esistenti sono
aggiornate: `ChatStepsTest.savedRunRebuildsTheSameSteps` (niente passo inventato) e `ModelTipTest` (`onModelTipShown`
riceve l'id della risposta). La guardia dei metodi dex e' verde: `verificaMetodiDexDebug` da' come metodo piu' grande di
PampAI `ResearchRunner.runTranche`, 11.280 unita' su 20.000. Room resta alla v14; nel diff non ci sono `engine/`, il
manifest o lo schema. I nomi `@Test` nuovi stanno sotto i 50 caratteri (il piu' lungo,
`countdownRowNeverEmptiesEachSecond`, ne ha 34).

### 14.4 Cosa resta per la `.6c` (e da guardare sul Tab)

- La striscia di lista sopra la tastiera (punto 8), col campo nuovo.
- Sul Tab, da ricontrollare: C9, C10 e C12 (le due file sopra il campo, punto 2, la cui causa e' dedotta); un video di 5
  s durante «riprovo fra N s» (punto 1); la frase del limite del giorno prima e dopo un ritorno in chat (punto 3); il
  consiglio dopo un riavvio a freddo (punto 5); i tick di `limite_breve` con l'interruttore acceso.
- Fuori perimetro, come da brief: «Riprova» con la chiave rifiutata, gli spazi della card, la frase rossa, il contatore
  delle versioni, lo scorrimento di «Rigenera» e l'`Error` fuso col `WaitTick` (`.6b2`/`.6b3`); gli apostrofi nelle
  impostazioni (`.9`).

## 15. Correzioni, giro 2

Il lavoro di Claude Opus 5.5 era già nel commit locale `eb16f5b`, con il verbale ancora fuori dal commit.
Codex GPT-6.3 Astra ha ripreso quel lavoro sullo stesso ramo a partire dalla base pubblicata `0ba2ed5`.
Il primo implementatore ha registrato le mutazioni in `pampai-6b1-giro2-mut3`. Ripristinando punto per punto
il comportamento di `0ba2ed5`, le prove nuove o riscritte hanno rilevato le regressioni. Fa eccezione
`LiveVisitTest.failedAtTakenOnceInViewModel`, che esercita un campo nuovo. Sul comportamento precedente cade
`AnswerEndTest.dayReturnKeptWhenRowRecomposes`. Nella ripresa sono stati conservati quei riscontri e aggiunte
le verifiche dei casi rimasti scoperti (§ 15.4).

### 15.1 Il bloccante: il seguito del fondo (riga 2 del collaudo)

**Cosa rompeva il ripiego del giro 1.** `FollowRepairRule` azzerava `touched` appena la lista era a meno di 48 dp dal fondo,
anche col dito ancora giù. Chi partiva dal fondo e trascinava in su a piccoli passi passava prima sotto i 48 dp
(`touched` falso), poi il seguito si spegneva «senza dito» e, alzato il dito, il ripiego lo riportava giù. Lo stesso con
tutto quello che non emette `DragInteraction`: la rotella, il trackpad, le azioni e il focus di TalkBack, la tastiera, il
tocco sul titolo. La prova del giro 1 non lo vedeva perché saltava da 0 a 900 px in un passo.

**La causa vera** (`engine/…/FluidFollowBottom.kt`, verificata con il registro nella prova): lo scorrimento animato in fondo
dopo l'invio (`toEnd`) gira **dentro** la `collect` e scorre della distanza misurata all'inizio (`animateScrollBy`). La
crescita della risposta durante la corsa (lo slot delle azioni, la seconda fila di tasti) resta fuori; finita la corsa la
distanza che resta diventa la base (`lastDistance`), quindi non conta come crescita, e il seguito è **ancora acceso**. La
lista resta sopra il fondo del residuo. Il registro della prova lo mostra: `scorre chi=senza dito … seguito=acceso`, poi
`fermo seguito=acceso distanza=110dp`. Il seguito non si spegneva: la causa del giro 1 era sbagliata, e il ripiego, che
aspettava un seguito spento, non scattava mai nel caso vero.

**P-67.** La verifica indipendente su `0ba2ed5` ha usato 40 messaggi, padding di 180 dp e lo slot della tastiera.
Dopo una prima fila da 80 dp sono arrivati altri 80 dp al quinto fotogramma. A xxhdpi il residuo era di **240 px**
con `follow=true`. Il difetto è confermato ed è già nella coda dell’engine. Il punto in R36 è
`engine-ai-ui/…/chat/FluidFollowBottom.kt`, righe 220–233. Il secondo campione prende il residuo come base.

**La regola locale.** `ChatRoute` monta `ChatFollow`, che mantiene `FluidFollowBottom(scroll)` sulla stessa lista.
PampAI guarda l’indice e lo scarto del primo elemento. Recupera solo dopo aver osservato una discesa che si ferma
col seguito ancora acceso, l’ultimo elemento visibile e più di 48 dp residui. Aspetta un fotogramma, ricontrolla
posizione, numero di elementi, seguito e distanza, poi chiama `jumpToEnd`. Una risalita annulla il recupero.
PampAI non scrive `scroll.follow`. Rimangono all’engine il distacco durante lo scorrimento, il riaggancio
al ritorno in fondo e il comando esplicito `revealLatest()`.

**Limite DC-1 in R36.** Con `isScrollInProgress` osservabile, il ramo alla riga 85 stacca oltre 48 dp.
La prova con dito e l’azione animata `SemanticsActions.ScrollBy` coprono questo caso. Se lo spostamento si conclude
fra due campioni, il ramo non viene percorso. Il lotto `pampai-6b1-giro2-verifiche` ha misurato i due casi
su `eb16f5b`, con la lista a 30 messaggi del test, 120 dp in fondo, xxhdpi e 90 fotogrammi dopo l’azione.

| Azione partendo dal fondo | Atteso | Osservato | Decisione di R36 |
|---|---|---|---|
| `performScrollToIndex(10)` | primo indice 10 | 25, di nuovo in fondo (34 nel caso indipendente con 40 messaggi) | Ultimo elemento fuori vista, `ScrollToEnd`, righe 87 e 228 |
| `dispatchRawDelta(-90 dp)` | distanza 270 px | 0 px dopo il consumo di −270 px | La distanza aumenta a lista ferma, `ChaseGrowth`, righe 88, 220 e 232 |

I due riproduttori con le asserzioni di posizione originarie e gli XML rossi sono conservati a parte sulla VM
(`verifiche/istantanee.patch`, `verifiche/feature-assistant/…ChatFollowTest.xml`). La copia
`verifiche/istantanee-sul-finale.patch` riporta le stesse asserzioni nel file finale. Questi due casi restano aperti
e sono esclusi dai conteggi verdi.
La guardia locale distingue la direzione, ma non può impedire il primo spostamento di R36. Anticipare la sua
`collect` da una seconda `snapshotFlow` dipenderebbe dall’ordine degli osservatori. Serve distinguere la risalita
dalla crescita nello stesso campione dell’engine (§ 14.2). Anche la soglia attraversata nell’ultimo fotogramma
del trascinamento può sfuggire a R36. Nessuna modifica all’engine e nessun ripristino di `FollowRepair`.

**Prove** (`ChatFollowTest`, Robolectric, una lista lunga di 30 messaggi con l'orologio fermo e i fotogrammi uno a uno;
cadono tutte sul codice di `0ba2ed5`):
- `growthDuringAnimatedScrollEndsAtBottom`: domanda mandata, l'engine scorre in fondo animato e dopo 4 fotogrammi la risposta
  cresce di 110 dp; alla fine la lista è in fondo (al più 3 px). Su `0ba2ed5`: **330 px sopra il fondo**, la causa vera.
- `fingerUpInSmallStepsStays`: il dito parte dal fondo, risale a passi di 24 px, si alza; la lista resta dove l'ha lasciata
  (seguito spento) e una crescita dopo non la tira giù. Su `0ba2ed5`: **riportata in fondo** (distanza 0).
- `scrollWithoutFingerStays`: lo scorrimento dell'azione di TalkBack (`SemanticsActions.ScrollBy`, come la rotella: dentro
  `scroll {}`, senza dito). Resta dov’è anche dopo un’ulteriore crescita di 110 dp. Un nuovo invio con
  `revealLatest()` la riporta in fondo. Su `0ba2ed5` era **riportata in fondo** dalla sola risalita.
- `debugLogTellsWhoScrolled`: il registro della `debug` dice il seguito, la distanza, chi scorre e il ritorno.
- Tolte: `ChatFollowRepair.kt` e `ChatPageTest.followLostByEngineScrollIsRestored`. `followBottomRunsOnTheScreenList`
  ora cerca `ChatFollow(scroll)` nella pagina e `FluidFollowBottom(scroll)` dentro `ChatFollow.kt`.

**Il registro `ChatFollow` (solo `debug`).** `MainActivity` dà `LocalChatFollowLog` = logcat solo con `BuildConfig.DEBUG`
(falso nella `prova`, che non è debuggable, e nella release: lì non si costruisce niente). Mai testo dei messaggi. Si
legge con `adb logcat -s ChatFollow`. Le righe:
- `inizio seguito=acceso|spento distanza=Ndp|fuori item=N` — la chat aperta («fuori»: l'ultimo item non è in vista);
- `scorre chi=dito|senza dito (engine, rotella, TalkBack, tastiera)|ChatFollow seguito=… distanza=…` — comincia uno
  scorrimento, e chi lo fa (il dito da `DragInteraction`; «senza dito» è l'engine dopo l'invio, o la rotella, TalkBack, la
  tastiera; «ChatFollow» è il ritorno della regola);
- `fermo seguito=… distanza=…` — lo scorrimento è finito: è la riga che dice se la lista è rimasta sopra il fondo;
- `risalita seguito=… distanza=…` — la prima posizione è arretrata a parità di numero di elementi e a lista ferma.
- `crescita=Ndp seguito=… distanza=…` — a lista ferma la distanza dal fondo è cresciuta (la risposta, le azioni, la
  tastiera);
- `item=N …` — un item in più (la domanda, la risposta);
- `seguito acceso|spento distanza=…` — l'engine ha cambiato il seguito (si vede al campione dopo);
- `torna in fondo da distanza=Ndp (seguito acceso, lista ferma)` — la regola di PampAI è scattata.
Nel caso simulato della riga 2 si leggono `scorre chi=senza dito …`, `fermo seguito=acceso distanza=110dp`,
`torna in fondo da distanza=110dp`. Se dopo un trascinamento compare `torna in fondo`, la DC-1 è rotta.

### 15.2 Gli altri punti

**1 · Rientro in una chat finita.** Su `0ba2ed5`, `LiveVisitTest.reopenedFinishedChatGivesNoTickText` riceveva
`[testo, null, testo]`. In `eb16f5b` il testo era già filtrato, ma `Idle → Done` a parità di id produceva ancora
`ReplyReady` a 32 ms. Adesso lo stesso osservatore del ViewModel pubblica il testo e l’evento di fine soltanto
se la risposta era in corso in questa visita. Un secondo `Done` non interrompe la coda. La nuova prova
`idleToDoneIsSilentInTrace` controlla il registro dell’engine per un secondo intero.

**2 · Il conto tagliato al 200 %.** *Correzione:* tolto `maxLines = 1`; il posto del conto (`rememberAutoRetrySlot`, al posto
di `widthIn`) è largo quanto la frase più larga e, in una riga più stretta, alto quanto la frase più alta andata a capo
(misurata una volta per larghezza): «Annulla» resta fermo anche in verticale mentre il conto scende. *Prova:*
`FailureRowsTest.countdownWrapsAtDoubleTextSize` (testo al 200 %, riga di 150 dp: va a capo, sta nella riga, «Annulla»
fermo a 74 e 38 s; **cade**: alta una riga). La classe gira con la grafica nativa.
Su **220 dp al 200 %** la prova verifica anche che «Annulla» stia sotto il conto e che il suo intero rettangolo
rimanga invariato a 74, 38, 90, 60 e 1 s e tornando a 74 s. Rimane il controllo a 150 dp.

**3 · Il ragionamento perde «Ci ho lavorato» (decisione dell'orchestratore).** *Correzione:* `ChatSteps.fromRun` dà **un**
passo di pensiero nella forma `done()` quando è entrato il modello che ragiona (`tierReached == DEEP`, `deepModel`, o un
modello `DEEP` fra i `models`) e per la ricerca approfondita. *La ricerca:* `acceptResearch` salva un run con esito
«research», senza strumenti né modelli (`addFailedRun`): prima non aveva mai il blocco (`runHasSteps` falso, anche prima
del giro 1). Con il run disponibile la riga usa direttamente i suoi passi, senza `runHasSteps`. *Prove:*
`ChatStepsTest.reasoningAndResearchKeepTheBlock` (nuova) e `finishedStepsReadAsDone` (riscritta: ora passa da `fromRun` su un
run del modello che ragiona, la strada vera). **Cadono** tutte e due.

**4 · Nessun salto del testo a fine risposta.** *Causa:* quasi tutte le risposte non hanno passi; a `Done` (passata la tenuta
di 400 ms o arrivato il run) l'intestazione passava a `None` e il testo saliva di 48 dp con la misura animata. *Regola:* le
righe di testo già a schermo non si spostano quando la risposta finisce. *Correzione:* il ViewModel sa se la domanda avrà
il blocco (`ChatSteps.storyOf` su ogni stato: uno strumento, il modello che ragiona, una ricerca che a `Done` porta le sue
letture; `LiveSteps.story` → `ChatUiState.liveStory`). Senza blocco la riga di stato se ne va **al primo testo**
(`Answering`), quando sotto non c'è ancora niente da leggere (il testo arriva con 250 ms di ritardo), o a `Done` se il testo
arriva tutto lì; il posto si chiude **di colpo** (nessuna misura animata verso `None`). Con il blocco la riga resta fino al
blocco, alto uguale. *Prove* (`AnswerEndTest`, la prima riga del testo prima e dopo `Done`, ±1 dp):
`firstLineStaysAtDoneSavedChat` (chat salvata: `Answering → Done → run`) e `firstLineStaysAtDoneNewChat` (la bolla viva della
chat nuova, dopo la tenuta). Sul codice di partenza il salto era di 48 dp.

Anche con una storia da raccontare l’attesa del run può superare i 400 ms. Prima il posto si chiudeva allo scadere
della tenuta. Adesso `ChatSteps.fromDone` usa il livello DEEP e i nomi degli strumenti già presenti in `Done`,
con la durata della risposta. Quando arriva il run diventa lui la fonte dei passi. Le due nuove prove
`deepInNewChatKeepsFirstLineAfterHold` e `researchKeepsFirstLineUntilLateRun` controllano la prima riga entro
±1 dp dopo la tenuta e il blocco «Ci ho lavorato». La seconda fa arrivare un run di ricerca senza modelli
né strumenti oltre un secondo dopo la fine.

**5 · Il ritorno stimato che riparte.** *Correzione:* l'ora del fallimento la prende il ViewModel una volta, al primo
`Failed` (`ChatUiState.liveFailedAtMillis`, con un orologio che le prove cambiano), e passa a `AssistantMessage` e
`LiveBubble`; niente più `remember` nella riga. *Prove:* `AnswerEndTest.dayReturnKeptWhenRowRecomposes` (la riga ricomposta
da zero dice ancora «circa 4 min», non 7; **cade**) e `LiveVisitTest.failedAtTakenOnceInViewModel` (l'ora resta quando
l'orologio va avanti; non cade sul vecchio codice perché il campo non c'era: prova il pezzo nuovo).

**6 · La frase dopo l'istante, e l'orologio indietro.** *Correzione* (`AriaFailures.dayReturn`): passato l'istante «Dovrebbero
essere già tornate: riprova, o aggiungi la chiave di un altro servizio.», senza «Puoi aspettare». Un istante più lontano
dell'attesa detta dal servizio (più un minuto di margine) o, senza attesa (una risposta salvata), di 24 h vuol dire un
orologio tirato indietro: la frase senza tempo. Il doppio KDoc su `text` è uno solo. *Prove:*
`AriaFailuresTest.dayReturnAfterInstantAndClockBack` (nuova) e `dayReturnCountsFromInstant` (aggiornata la frase dopo
l'istante). **Cadono** tutte e due.

**7 · `rememberSteadySteps` (N3).** *Correzione:* la chiave del ritardo è l'identità dell'ultimo passo (quanti passi, tipo,
icona, app), non la lista intera; le parole si leggono con `rememberUpdatedState`. *Prova:*
`StatusRowTest.newStepWithFastWordsArrives` aggiorna le parole ogni 50 ms esatti
(`ignoreFrameDuration = true` evita l’arrotondamento a 64 ms). Il passo deve apparire tra 120 e 200 ms e mostrare
le parole aggiornate. Su `0ba2ed5` non arrivava mai.

**8 · La scelta del modello (N5).** La guida di R36 assegna `chosenAtMillis` in `FluidAiStyleGuide.kt:95`.
In `FluidAiModelStyle.kt:147–173` anche i comandi delle impostazioni assegnano o conservano la data.
La funzione del ViewModel accetta però anche una scelta senza data. Entrambi i casi perdevano `tipShown`.
`ModelStyleEdits.update` rilegge sotto lo stesso mutex e conserva il segno già scritto. Tutti gli altri campi
vengono dalla scelta ricevuta. La regola vale per l’avvio, la comparsa del consiglio, la guida in chat,
le impostazioni e l’applicazione dello stile alla verifica di un nuovo servizio. Il mutex resta preso fino alla
scrittura dell’engine. L’archivio di R36 espone solo `current()` e `setModelStyle()` (`AiSettingsStore.kt:292,311`).
La garanzia riguarda gli scrittori di PampAI nello stesso processo.

- `tipGoneAfterRestartOnSameStore` sovrappone la scrittura dell’avvio e quella della chat, poi ricrea il ViewModel.
- `oldStyleCopyKeepsTipAndNewChoice` parte dalla copia precedente a `onModelTipShown(11L)`, cambia `freeOnly`
  a falso senza data e verifica la scelta completa e la visita successiva.
- `staleStylePreservesShownTip` passa dalle impostazioni, con data, prima applicando lo stile e poi salvando
  la scelta manuale. Conserva il segno e verifica tutti i campi.

**9 · Ordine dei colpi e uscita dalla chat (N1).** La prova recuperata `replyReadyAfterTheTicks` copre il
passaggio da `Answering`. Con il ViewModel e il registro veri, `workingDirectToDoneTicksBeforeReady` ha mostrato
su `eb16f5b` la fine a 64 ms e i tick a 314, 398, 482 e 566 ms. Il precedente `yield()` poteva leggere il ticker
ancora a riposo. Adesso il ViewModel pubblica il testo prima dell’evento e `ReplyHaptics` aspetta la conclusione
dei tick di quel testo, entro 500 ms e senza bloccare gli altri eventi. A 250 + 3 × 84 = 502 ms il quarto colpo
sarebbe in ritardo. Il ticker scarta la coda che non trova posto entro la finestra di arrivo di 450 ms.
`changingChatCancelsPendingHaptics` e `focusLossCancelsPendingHaptics` interrompono l’attesa dopo 80 ms e
tornano prima del primo tick. Cambiando chat si azzera il testo. Uscendo da `RESUMED` o perdendo il fuoco si
cancellano sia i tick sia la fine in attesa. Al rientro il testo già visibile è considerato letto.

**10 · `Working → Done` senza `Answering` (il caso del Tab).** *Prove:* `AnswerEndTest.workingToDoneShowsRowThenBlock` (col
modello che ragiona: la riga di stato mentre lavora, poi il blocco «Ci ho lavorato», e il testo arrivato a `Done` non si
muove; **cade**: niente blocco), `AnswerEndTest.workingToDonePlainLeavesNoGap` (del solo modello: la riga se ne va a `Done`,
il testo non si muove col run; **cade**: 48 dp) e `LiveVisitTest.workingThenDoneGivesTickText` (il testo finale arriva al
tick, e riaprendo no; **cade** sulla seconda parte, la prima c'era già nel giro 1).

### 15.3 Note lasciate

- **Il consiglio e la versione mostrata.** `tipAnchor` lega il consiglio all'id della risposta; con le frecce delle versioni
  la risposta mostrata può cambiare sotto. Lo lascio legato al messaggio (l'id della versione dove è comparso): passando a
  un'altra versione il consiglio non c'è, tornando ricompare finché la chat è aperta. È una riga: va bene così.
- **`WorkingSteps` col moto a zero** (già dichiarato nel § 14.1, punto 1): resta finché l'engine non tiene la frase
  vecchia fino alla nuova (§ 14.2, punto 1).
- **La riga di stato senza blocco** ora se ne va al primo testo: durante la scrittura di una risposta senza strumenti né
  ragionamento non c'è più la Perla accanto al testo. Da guardare sul Tab.

### 15.4 Suite completa

**Il lotto precedente.** Il 10 dicembre `pampai-6b1-giro2-suite` è terminato con **FAIL** alle 15:30 UTC.
Il file temporaneo `suite2.log` non era più presente alla ripresa. Lo storico di gradle-slots, il log del demone
`daemon-493101.out.log` e i 209 XML salvati prima di ogni nuova build identificano una sola caduta su 1.553 prove.
Core 1.033 su 1.033, feature 389 su 390, app 130 su 130. Nessun errore o salto.
`FromAppsSearchUiTest.enterShowAllThenCloseKeyClears` si fermava a «1 risultato» (righe 353 e 441).
Invio salva la parola fra le recenti. In R36 `FluidSearchIndex.writeRecents` incrementa la generazione
(`FluidSearchIndex.kt:962`) e `FluidSearchUi.kt:438–443` avvia una seconda ricerca asincrona. La prova
attende ora la parola nelle recenti e il risultato visibile, mantenendo tutte le asserzioni su testo,
card, pulsanti e chiusura. È cambiata solo la sincronizzazione del test, senza modifiche alla pagina «Dalle app».

**Verifiche aggiunte.** Il lotto `pampai-6b1-giro2-verifiche` ha dato **FAIL**, 8 cadute su 68 in 261 s.
Due riguardano il limite R36 documentato nel § 15.1, due lo stile e quattro l’aptica (§ 15.2).
I 22 test di `FromAppsSearchUiTest` hanno superato questo lotto.

Nel lotto `pampai-6b1-giro2-correzioni` (327 s) sono passate 112 prove su 113, comprese le sei nuove che cadevano
su stile e aptica. In `focusBackMidAnswerTicksAgain` la finestra simulata cambiava stato senza notificare la
`snapshotFlow` con l’orologio fermo. Ora `Window.focus` invia le notifiche dello snapshot a ogni cambio.
Restano entrambe le asserzioni, sui tick dei nuovi pezzi e sull’unico `ReplyReady`.

**Suite finale dell’11 dicembre 2026.** Il runner ha registrato
`[gradle-slots] FINE pampai-6b1-giro2-finale: PASS, exit 0 in 501 s`. Esecuzione nel worktree della VM
con `:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun
:app:testDebugUnitTest --rerun :app:assembleDebug --max-workers=2 --no-build-cache`.
Uno script di inizializzazione esterno ha disattivato la firma della variante debug solo per la build sulla VM.

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 132 | 1.033 | 0 | 0 | 0 |
| `:feature-assistant` | 61 | 398 | 0 | 0 | 0 |
| `:app` | 16 | 130 | 0 | 0 | 0 |
| **Totale** | **209** | **1.561** | **0** | **0** | **0** |

Per ogni XML sono stati controllati l’istante di avvio della classe e la data di scrittura del file rispetto
all’inizio del lotto (20:48:06 UTC), i singoli casi e i conteggi. Tutte le classi del lotto interrotto sono presenti.
Rispetto a `0ba2ed5` ci sono 25 nuovi metodi di prova e uno sostituito (§ 15.1), quindi 24 prove in più.
Tutti i 25 nomi nuovi compaiono negli XML. Il più lungo è `growthDuringAnimatedScrollEndsAtBottom`, 38 caratteri.
Nella ripresa si sono aggiunte otto prove alle 1.553 recuperate, quattro sull’aptica, due sullo stile e due
sulla posizione del testo dopo la tenuta.

`assembleDebug` e `verificaMetodiDexDebug` sono passati su `app-debug-unsigned.apk`.
Il massimo dell’APK è `FPREngine.<clinit>` (28.949 unità su 60.000), quello di PampAI
è `ResearchRunner.runTranche` (11.280 su 20.000). `apksigner verify` conferma l’assenza di firma.
Nessuna build `prova` o release e nessun nuovo collaudo su dispositivo in questa ripresa.
R36 resta a `9ef28de4`, Room alla v14. Nessuna modifica a schemi, manifest, piano o altre sottofasi.

## 16. Correzioni dopo il Tab S9, giro 3

Il giro riguarda B1 e C1–C3 dei due verbali della verifica 5. Sulla VM il worktree era pulito a
`492504333e9e117e26cd8cdaeeb1eeff87a3db0f`, senza altri incarichi o build su questo checkout.
Il fast-forward a `ef20db50eb4947c77c5d5495bdf6fca70d06206b` ha aggiunto solo cinque verbali.
Tutte le riproduzioni iniziali usano quindi il codice di `4925043`. Prima di eseguirle ho copiato i 209 XML
del giro 2 (1.561 casi) fuori dal worktree.

### 16.1 Riproduzione

Tutti i lotti sono passati da `gradle_prepare` e dal runner di gradle-slots, sul ramo
`f12/6b1-pagina-risposta-aptica`. I nomi dei lotti iniziano con `pampai-6b1-giro3-`.
I log con la riga FINE, le modifiche provate e gli XML sono sulla VM in
`/home/builder/pampai-6b1-giro3-verbali-1797023260500/`, nelle cartelle dei rispettivi lotti.

- `rosso` ha dato FAIL in 128 s, con 15 cadute su 57 prove. Dodici hanno raggiunto il passaggio da verificare.
  In due prove di rientro il freno di 66 ms del ViewModel era ancora attivo. Nella prova del conto
  il primo aggiornamento dello snapshot non era ancora stato applicato.
- `rosso2` ha dato FAIL in 90 s, con 4 cadute su 7 prove. Prima di ogni misura ho fatto avanzare
  anche il Looper di Android per il ViewModel e inviato le notifiche dello snapshot per il conto.
  Ora cadono entrambe le misure di posizione e il passaggio a un altro servizio. Cade anche il nuovo
  caso del primo id consegnato dopo `Done`. I tre controlli verdi coprono l'id durante la risposta,
  il distacco dei tick tornando dalla chat vuota e il tocco rapido sulla lista.

Sono **16 prove rosse distinte** contando separatamente le varianti dello stesso rilievo.
I lotti si sovrappongono. Nei lotti filtrati contano le classi con casi eseguiti.

### 16.2 Aptica

**B1 · 84 ms a cavallo del primo piano.** `focusKeepsTickGap` e `lifecycleKeepsTickGap` usano «Riduci
animazioni» e `On`, avanzamenti esatti e controllo della disiscrizione e della nuova iscrizione.
In entrambi i casi il registro di R36 dava 32, 96, 180, …, 1.020 ms, cioè **64 ms fra i primi due
colpi e 13 richieste in 988 ms**. `ReplyHaptics` conserva ora lo stesso `ReplyTicker` nella pagina
anche quando si perde il fuoco o si scende da `RESUMED` a `STARTED`. Il riavvio azzera i dovuti
e salta il testo già visibile. `reset()` conserva l'istante del colpo precedente. Si verificano
tutte le coppie, tutte le finestre mobili di un secondo e la presenza dei colpi successivi.
Ora entrambi i registri danno 32, 116, 200, …, 1.040 ms. Il tredicesimo è a **+1.008 ms**,
con un minimo di **84 ms** e al massimo **12 in ogni finestra di 1.000 ms**.

**C1 · Domanda in coda.** `queuedQuestionKeepsBothEnds` passa da `send` e dalla coda vera del
ViewModel, col runtime simulato. Il secondo controllo preliminare viene sbloccato a +80 ms.
Con due domande e due risposte uguali suonava solo la seconda fine, a 1.594 ms.
Ora l'avvio della seconda risposta scarta i tick residui della prima e lascia passare la sua fine.
Il registro contiene due `ReplyReady`, a **144 e 1.594 ms**, e solo i tick della seconda,
a 1.426, 1.510 e 1.594 ms, tutti prima della fine nell'ordine del registro.

**C2 · Rientro e nascita di una chat.** In `returningMidAnswerTicksOnlyNewText` «Ciao» suonava
a 282 e 366 ms e una seconda volta a 982 e 1.066 ms tornando da B. Il ViewModel conserva nel
campione il testo già presente al rientro. Il ticker lo segna come letto anche se il flusso ha
accorpato un altro pezzo. Ora trascorrono 600 ms in silenzio e «!» produce un tick.
`returnFromEmptyChatKeepsTickGap` controlla anche i nuovi caratteri con il moto ridotto.
Il primo id assegnato alla domanda dell'app conserva la visita. In `firstIdKeepsPendingTicksAndEnd`
l'id durante la scrittura funzionava già. In `firstIdAfterDoneKeepsPendingEnd` a +80 ms
si perdevano tutti i tick e la fine. Ora passano entrambe le sequenze con un'unica fine.

**C3 · Consegna tardiva.** `lateEndInEmptyChatIsSilent` e `lateEndWithIdenticalTextIsSilent`
fermano l'evento dopo l'emissione e lo liberano solo quando B è già visibile. Prima il registro mostrava
la fine di A a 128 ms con B vuota e a 760 ms con testo uguale. `ChatViewModel` associa ora
una visita e un numero di risposta al campione e all'evento prima della consegna. `ChatRoute`
usa i flussi interni con queste informazioni. I tipi pubblici di `answeringText` e `hapticEvents`
restano invariati. Al momento del colpo si ricontrollano visita e primo piano, e per i tick
anche la risposta. Il testo serve a contare i caratteri. In B rimangono i suoi tick e nessuna fine di A.
`lateEndAfterAnotherVisitIsSilent` ripete la consegna dopo A → B → A. La nuova visita ad A resta silenziosa.

### 16.3 Scorrimento e posizione del testo

**B1 · Strumento a livello CHAT.** `toolReturnBeforeRun` e `toolReturnBeforeDone` attraversano
il ViewModel, una risposta con strumento, A → B → A, un altro pezzo e un secondo di lettura.
Nella colonna fissa, al fotogramma 2 la prima riga era già scesa da 0 a 2 dp, oltre ±1 dp,
sia col `Done` per primo sia col run per primo. La prova si fermava a quel primo scarto.
`LiveSteps` segue ora gli stati del lavoro effettivo nel runtime. Il filtro della pagina nasconde la
risposta in B senza cancellare lo strumento. Al rientro la riga è già presente. La prova controlla
40 fotogrammi a ogni consegna, il blocco finale e l'azzeramento alla risposta CHAT successiva.
In entrambi gli ordini la lettura parte da **48 dp** e rimane entro ±1 dp.

**C1 · Conto e cambio di servizio.** `switchingNeverRestoresFirstCount` legge `FluidAssistantStatusShown`
scendendo da 20 a 1 s e durante i 13 fotogrammi successivi. Al fotogramma 0 del cambio si
rivedevano 20 s. `rememberSteadySteps` registra con `SideEffect` anche le parole mostrate subito.
Durante i 120 ms rimane l'ultimo valore visibile, poi arriva la nuova frase. Il ritardo dipende
ancora dall'identità del passo, anche con parole aggiornate ogni 50 ms.

**C2 · Stop ed errore con testo DEEP già visibile.** Le quattro prove `deepStopKeepsPartial`,
`deepFailureKeepsPartial`, `deepStopKeepsNewBubble` e `deepFailureKeepsNewBubble` hanno misurato
al fotogramma 1 una risalita di **48 dp**, da 48 a 0 nella chat salvata e da 115 a 67 nella nuova.
`AnswerHeader` conserva il fatto osservato che quel messaggio stava già mostrando testo DEEP.
In caso di interruzione con testo usa il passo di pensiero di `ChatSteps`, chiuso, dando precedenza
ai passi del run. La durata compare solo quando è nota. Le prove controllano 75 fotogrammi
a partire dal primo, compreso il run senza livello dopo 512 ms nella chat salvata, e l'assenza
dello stato di lavoro. Un run senza livello né tracce non permette di ricostruire da solo il
ragionamento alla riapertura di una bolla smontata. Non si aggiungono dati a Room.

**C3 · Interruzione della discesa.** Con la stessa lista a xxhdpi e `stopScroll(UserInput)`
al quarto fotogramma, `engineStopKeepsPosition` conserva **513 px** con R36 da sola e seguito
acceso. In `userStopKeepsPosition` PampAI scriveva «torna in fondo» e scendeva da 513 a 0 px.
Anche dopo una crescita di 110 dp e altri due fotogrammi (`userStopAfterGrowthStays`) completava
la discesa da 698 a 0 px. Anche con crescita la persona può interrompere la corsa.
Ora dopo 90 fotogrammi le due distanze restano rispettivamente **513 e 698 px**, senza ritorno locale.
Il tocco rapido (`quickTouchDuringDescent`) e il trascinamento mantenuto (`dragDuringDescentStays`)
già fermavano la lista, rispettivamente a 513 e 633 px con seguito spento. Il controesempio
confermato è l'interruzione tra i campioni con seguito ancora acceso.

`ChatFollow` prende chiave e scarto di un elemento che sarà visibile al fondo iniziale.
A corsa ferma, dopo un fotogramma stabile, richiede che l'elemento sia arrivato entro un pixel
dalla posizione prevista. Solo allora una distanza residua oltre 48 dp dimostra la crescita
rimasta fuori dalla corsa. Se manca il riferimento, la lista cambia numero di elementi, risale,
viene trascinata o ha il seguito spento, il recupero si astiene. PampAI non scrive `follow`.
Restano le prove del recupero di 110 dp a corsa completa, del registro, del gesto lento, dell'azione
semantica animata e di `revealLatest()` all'invio esplicito. In più, `growthWithKeyboardSlotReachesEnd`
usa 40 elementi iniziali, 180 dp di padding e lo spazio della tastiera in coda. La risposta passa
da 80 a 160 dp al quinto fotogramma. Il registro segnala il recupero degli 80 dp e la distanza finale è 0 px.

### 16.4 Note dei due verbali e limiti

- **Aptica N1.** Restano la consegna diretta `Working → Done` coi tick prima della fine e il
  silenzio al primo stato, a `Idle → Done`, dopo una perdita del fuoco e riaprendo una chat finita.
  Il registro misura le richieste al motore. La risposta fisica richiede un dispositivo. Il limite viene conservato fra le sottoscrizioni
  della pagina montata. Una ricreazione completa della composizione crea un nuovo ticker.
  `ReplyTicker.poll` da solo può ancora restituire un dovuto se il filo riparte tardi.
  Alla consegna di `ReplyReady` il consumatore chiude quella risposta anche dopo il timeout.
  `timeoutClosesOnlyThatReply` blocca l'orologio del ticker oltre la scadenza, lo libera e verifica
  che nessun tick segua la fine e che i tick e la fine della risposta successiva funzionino.
  La soglia di 500 ms riguarda l'attesa dalla ricezione dell'evento, senza garanzia di tempo reale
  se il filo principale è bloccato. Gli stati saltati a monte da `StateFlow` non sono ricostruibili.
- **Aptica N2 e ora del fallimento.** Invariati i limiti del § 15.2. In assenza dell'istante
  persistito, il ritorno A → B → A dopo `Idle` può ricalcolare l'ora di un errore vivo.
  Un orologio riportato indietro di due ore può dare una stima diversa per un errore salvato
  rispetto a quello vivo. La riga smette di leggere l'ora alla prima scadenza, quindi una correzione
  indietro successiva può richiedere la riapertura. Nessun cambio alla politica di riprovo.
- **Aptica N3.** Il mutex conserva `tipShown`. Il caricamento dei cataloghi della guida prima del mutex
  può ancora ritardare una scelta rispetto a quella delle impostazioni sugli altri campi.
  La prova sullo store non dimostra che la chat fosse visibile durante l'avvio.
- **Dalle app.** Rimane la sincronizzazione del § 15.4 per recenti, risultato e chiusura.
  Nessun rallentamento artificiale della seconda ricerca in questo giro.
- **DC-1 e P-67.** I due movimenti istantanei del § 15.1 restano in carico a R36
  (`FluidFollowBottom.kt`, righe 85–89 e 213–233). Nessuna duplicazione dei riproduttori,
  nessuna inclusione nel totale verde. Anche l'attraversamento della soglia al solo rilascio
  può sfuggire all'engine. Il recupero richiede l'ultimo elemento misurabile e un riferimento
  rimasto visibile. I gesti simulati non attestano ogni frequenza di campionamento o una rotella reale.
- **Rientro dalle impostazioni.** Resta da misurare il caso del campo temporaneamente alto zero
  con messaggi cresciuti durante l'assenza e seguito salvato vicino a 48 dp.
- **Testo al 200 %.** Rimangono le prove del conto automatico a 220 e 150 dp.
  L'attesa breve nella riga di R36 può finire coi puntini (`FluidAssistantStatusRow.kt`,
  righe 172–204 e 331–337). Non è stata rifatta la verifica visiva e accessibile di entrambe
  le attese a 220 dp.
- **Comandi rapidi.** Dopo i 400 ms, se manca il run locale, `fromDone` può ancora
  mostrare temporaneamente un blocco per `timer_crea`. Il run locale lo esclude.
  La consegna tardiva di quel run resta un'ipotesi da collaudare.

Le note su orologio, scelte concorrenti, ricerca, ripristino, accessibilità e comandi rapidi
restano fuori dai rilievi B e C. Nessuna modifica alle rispettive politiche o a R36.

### 16.5 Esiti dopo le correzioni

- `mirate` ha dato PASS in 141 s, 105 prove su 105 in nove classi. Sono verdi tutte le 16 prove
  che hanno riprodotto i rilievi e i cinque controlli che passavano già sulla base.
- `confini` ha dato PASS in 124 s, 108 su 108 sulle stesse classi. Include le tre verifiche
  aggiuntive sulla consegna dopo A → B → A, sulla scadenza dei 500 ms e sulla crescita
  prima dell'elemento della tastiera. Stato, passi e indicazione del blocco passano insieme
  dal filtro del proprietario e dal freno di 66 ms della pagina.

**Suite completa dell'11 dicembre 2026.** Il runner ha registrato
`[gradle-slots] FINE pampai-6b1-giro3-finale: PASS, exit 0 in 297 s`, senza attesa in coda.
Nel worktree della VM ho eseguito `:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug
--max-workers=2 --no-build-cache` con lo stesso script esterno `unsigned.gradle` del giro 2.

| Modulo | XML freschi | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 132 | 1.033 | 0 | 0 | 0 |
| `:feature-assistant` | 61 | 422 | 0 | 0 | 0 |
| `:app` | 16 | 130 | 0 | 0 | 0 |
| **Totale** | **209** | **1.585** | **0** | **0** | **0** |

Per ogni XML ho verificato ora di avvio della classe e scrittura del file dopo l'inizio del lotto
(21:22:39 UTC), casi singoli e totali. Tutte le classi e tutte le 1.561 prove precedenti sono presenti.
I 24 nuovi metodi coincidono con le aggiunte negli XML. Il nome più lungo è
`returningMidAnswerTicksOnlyNewText` (34 caratteri). Ogni caso rosso del § 16.1 è verde anche qui.
Il confronto fra codice e prove del lotto finale e quelli della consegna non dà differenze.

`assembleDebug` e `verificaMetodiDexDebug` sono passati. Il massimo dell'APK è
`FPREngine.<clinit>` (28.949 su 60.000 unità), quello di PampAI è `ResearchRunner.runTranche`
(11.280 su 20.000). Il rapporto è in `app/build/reports/dex-metodi/debug.txt`.
La firma è stata disattivata solo per la debug locale. Per
`app/build/outputs/apk/debug/app-debug-unsigned.apk`, `apksigner verify` dà l'esito atteso
`DOES NOT VERIFY` per assenza del manifest di firma.
SHA-256 `ab0e276e4541aa34036ad642323dcba0b6f45742b9c5794a2fdd9377d04c6853`.

Il giro si limita alla VM, con JVM e Robolectric. Nessun dispositivo, build firmata, variante
`prova` o release, chiamata IA o pubblicazione. Engine R36 fermo a
`9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`, Room v14. Invariati `engine.properties`, schemi,
manifest, piano, STATO, contratti pubblici e altre sottofasi.

## 17. Verifiche sul PC e APK firmati del terzo giro

L'11 dicembre abbiamo portato il worktree `D:\t3-worktrees\pampai\f12-6b1` per avanzamento
diretto a `8ce4f02eb281499dc93f82efdaedb17e6be12067`. È il codice della suite del § 16.
Il database resta alla versione 14, senza modifiche agli schemi o ai permessi. L'engine è
la R36, commit `9ef28de4`.

### 17.1 Revisione del delta

Due verifiche statiche indipendenti di `ef20db5..8ce4f02` hanno chiuso i rispettivi B1 e C1–C3.

| Perimetro | Verdetto | Verbale |
|---|---|---|
| Vibrazioni, passaggio fra chat, domande in coda | UNISCE | [Verifica 6, aptica](revisioni/F6b1-verifica6-aptica.md) |
| Risalita, fine risposta, cambio di servizio, interruzione | UNISCE | [Verifica 6, scorrimento](revisioni/F6b1-verifica6-scorrimento.md) |

Le 1.585 prove del § 16 sono state eseguite sulla VM. I revisori hanno letto il codice e le prove.
I due spostamenti istantanei di R36 restano in carico all'engine con P-67, insieme a P-45.
Il [verbale sul codice precedente](revisioni/F6b1-verifica5-rosso-pc.md) riporta le misure locali
che l'engine ha confrontato con gli XML. La correzione isolata dell'engine non fa parte di questi APK.

### 17.2 Compilazione e firma

Il lotto locale `pampai-6b1-r6-apk` ha completato `:app:assembleDebug`, `:app:assembleProva`,
`:app:lintVitalProva` e `:app:processReleaseManifest` con `--no-build-cache` e due lavoratori.
Il runner ha registrato `FINE` con esito PASS in 220 s. Log in
`D:\pampai-build\f12-6b1\pampai-6b1-r6-apk.log`.

| Variante | SHA-256 dell'APK | Metodo più grande di PampAI, limite 20.000 |
|---|---|---:|
| debug | `F9FC592DBC3B0D50D3DB9CE3F793853E8C6B8EA4227D87EB3BD92F01588ED42E` | 11.280 |
| prova, R8 | `5E6292D7DFC163846BBC156C138CA17317926FEF0CCA8F11691F83DE7B86675D` | 6.328 |

`apksigner verify` ha confermato per entrambi la firma v3 e lo stesso certificato dell'APK
archiviato del Tab S9. `aapt2` ha letto per entrambi `dev.pampa.pampai.debug`, codice 11.
Solo la variante debug consente il debug. Il manifest unito della release mantiene
`dev.pampa.pampai` e non dichiara ricevitori di prova. Il nome della variante di prova
compare tra le applicazioni interrogabili, fuori dai componenti registrati.

La precedente compilazione `pampai-6b1-r5-apk` (630 s, PASS) è archiviata separatamente in
`D:\pampai-build\f12-6b1\evidence\apk-4cef68b`. Il ricontrollo visivo del terzo giro è
assegnato all'emulatore `Pampa_Tablet` con gli hash della tabella. Gli esiti sul Tab S9 del
10 dicembre si riferiscono alla versione del primo collaudo.

### 17.3 Ricontrollo visivo bloccato l'11 dicembre

L'emulatore Android 15 si è spento due volte subito dopo «Lo faccio dopo, dalle impostazioni».
Anche dopo l'unico recupero, T3 ha restituito `device 'emulator-5556' not found` e ha rilevato
l'emulatore spento. Mancano i registri del momento dell'arresto. La causa resta sconosciuta.

I due hash coincidono con il § 17.2. È stata installata soltanto la debug. La chat non è stata
raggiunta. Restano da verificare la posizione delle azioni, il conto, il rientro, il testo,
le richieste di vibrazione e il comportamento della variante R8. Il copione è stato spento,
la chiave finta rimossa, il pacchetto disinstallato e il lucchetto rilasciato.

Il [verbale del ricontrollo](revisioni/F6b1-qa-emulatore-tablet-giro3.md) riporta tempi, limiti
e prove del ripristino. La sottofase resta aperta prima dell'unione a `main`.

## 18. Ritocchi grafici e correzioni dopo le verifiche

Chiude i due verbali della verifica 1 dei ritocchi grafici:
[chat](revisioni/F6b1-design-verifica1-chat.md) e [impostazioni](revisioni/F6b1-design-verifica1-impostazioni.md).
Base `02f1e54`, ramo `design/aria-minimale`. Engine, Room (v14), manifest e permessi non sono cambiati.
Percorso base dei file: `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`.

### 18.1 Commit

| Commit | Contenuto |
|---|---|
| `dcf13a9` | Marchi dal produttore e loghi WebP da 96 px (punti 9 e 14) |
| `104d094` | Licenza di Lobe Icons, ricerca, «Stato di Aria», permesso dopo la rotazione, «questa chat» (punti 8, 11, 12, 13, 16) |
| `6837729` | Menu dei modelli coi soli gratuiti, «Selezionato» una volta, Stop protetto dal doppio tocco (punti 6, 10, 13, 15) |
| `1a0dafa` | Cronologia e riprovo, pannelli del composer, «+», tocco del modello in alto, prove mancanti (punti 1–5, 7, 17) |
| `8101918` | Il catalogo completo nasconde i modelli a pagamento con «Solo modelli gratuiti»; «Nessun modello gratuito» porta a «Gestisci modelli» (seguito del punto 10) |

### 18.2 Punto per punto

**Dal verbale della chat**

1. **Riprovo e «Conversazioni» sul telefono** (`PampaiRoot.kt`, `chat/ChatRoute.kt`, `chat/ChatViewModel.kt`).
   `ChatRoute` ha un parametro `pausedBehind`; la Home gli passa «la rotta in cima è `Routes.History`». Con la
   cronologia davanti `ON_STOP` e l'uscita dalla composizione chiamano `onChatHidden` come per un cambio di
   configurazione: il conto va in `hold()` e `onChatVisible()` lo riprende con Indietro. Scegliere un'altra
   conversazione (`open`) o «Nuova chat» (`newConversation`) lo fermano come prima; le altre pagine
   (impostazioni ecc.) lo fermano come prima. Come per la rotazione, coda e preparazioni in corso si fermano
   comunque e la coda riparte al ritorno.
2. **Pannelli al cambio di chat** (`chat/ContextRing.kt`, `chat/ChatComposer.kt`). L'anello ha `resetKey` (l'id
   della conversazione): `open` è ricordato con quella chiave. Il menu «+» oltre alla generazione della bozza
   guarda anche l'id della conversazione: si chiude anche quando la chat cambia senza passare dal ViewModel
   (notifica, «Ultima»).
3. **Pannello sopra la bozza in orizzontale** (`chat/ComposerPopover.kt`). Il pannello si appoggia sempre sopra
   la barra intera (`bar.top`), mai sopra il «+» in fondo alla riga; l'altezza resta limitata allo spazio sopra
   (minimo 56 dp) e il contenuto scorre.
4. **Accessibilità del «+»** (`chat/ChatComposer.kt`, `chat/PlusMenu.kt`, `chat/ComposerMenus.kt`). A menu
   aperto l'etichetta è «Chiudi il menu Allega o scegli». Con la tastiera, Tab dal «+» aperto va alla prima voce
   (Fotocamera) con `focusProperties { next = … }`; il `FocusRequester` sta sulla voce, non su un gruppo (su un
   gruppo Compose lancia «This function should only be used for 2-D focus search» al primo Tab: trovato dalla
   prova e corretto prima del commit). L'ordine di TalkBack resta aperto (§ 18.5).
5. **Tocco del modello in alto** (`chat/AssistantControls.kt`). In versione compatta il nodo che si tocca e che
   TalkBack legge è alto 48 dp (`requiredHeightIn`), il disegno resta di 46 dp. La prova tocca il dp sopra il
   disegno e il menu si apre.
6. **Doppio tocco su Invio** (`chat/AssistantComposer.kt`). Il tasto finale ricorda quando ha inviato; uno Stop
   entro `STOP_GUARD_MS` = 400 ms si ignora. Vale solo per il tasto finale: lo Stop separato accanto
   all'invio in coda e quello della voce non cambiano.
7. **Prove mancanti** (`ChatPageTest`, `ComposerPopoverTest`): vedi § 18.3.

**Dal verbale delle impostazioni**

8. **Licenza di Lobe Icons** (`settings/SettingsRoute.kt`). `PampaiLicenses` = licenze dell'engine + Lobe Icons
   (LobeHub — Copyright 2023, MIT, con «I marchi appartengono ai rispettivi titolari»); la pagina Informazioni
   usa `fluidLicensesSection(licences = PampaiLicenses)`. Il testo intero resta in
   `assets/licenses/lobe-icons.txt`.
9. **Loghi** (`res/drawable-nodpi/aria_logo_*`). Il disegno più grande è il marchio da 36 dp del selettore, con
   l'immagine al 74%: 26,6 dp × 3,5 = 93 px, arrotondato a 96 px (multiplo di 8, mai sotto la misura). I 19 PNG
   da 640×640 sono diventati WebP senza perdita (VP8L) da 96×96 con la trasparenza, ridotti con Lanczos; stessi
   nomi delle risorse, codice invariato; 136 KB → 56 KB su disco, e ogni decodifica passa da circa 1,6 MB a
   36 KB. Confronto: le due serie ridotte a 70 px (la misura sul telefono a 420 dpi) affiancate su fondo bianco
   non mostrano differenze a vista; le differenze numeriche più alte (Gemma, Perplexity, MiniMax) vengono dal
   campionamento bilineare del PNG grande, più seghettato di quello nuovo.
10. **«Solo modelli gratuiti» nel menu rapido** (`chat/ExactModelPicker.kt`, `chat/ChatRoute.kt`).
    `quickModels` riceve le impostazioni e i cataloghi e scarta i modelli che `AiFreeOnly` non lascerebbe partire
    (solo OpenRouter: Groq e Gemini restano, come nel resto dell'app), anche se sono la scelta salvata o un
    preferito. Se il filtro toglie tutto compare la riga «Nessun modello gratuito», che apre «Tutti i modelli».
    Con `8101918` anche il foglio completo («Tutti i modelli») nasconde i modelli a pagamento quando il filtro è
    acceso, e lo dice con la nota «“Solo modelli gratuiti” è acceso: i modelli a pagamento non compaiono.»; se non
    resta nessun gratuito, il foglio dice «Nessun modello gratuito disponibile. Puoi spegnere “Solo modelli gratuiti”
    in Modelli.». La riga «Nessun modello gratuito» del menu rapido ora porta a «Gestisci modelli», dove il filtro si
    spegne, quando chi usa il comando la offre (la barra della chat); altrimenti apre ancora il foglio. Prova:
    `noFreeModelOpensModelSettings` (§ 18.3). Il giro 2 estende la stessa regola a Impostazioni → Modelli e
    all'overlay (§ 18.6, punto 2).
11. **Ricerca nelle impostazioni** (`settings/SettingsDirectory.kt`). Parole vuote ampliate (articoli,
    preposizioni, «come, dove, cosa, posso, voglio, metto, cambio, imposto…»; «non» resta, «non disturbare» è
    una voce); se la ricerca è fatta solo di parole vuote si tengono quelle. Le parole da cinque lettere in su si
    confrontano senza l'ultima lettera («modello» → «modelli», «chiave» → «chiavi», «scura» → «scuro»). Basta
    una parola trovata; l'ordine è per parole trovate, poi per parole nel titolo, poi l'ordine dell'indice.
12. **«Stato di Aria»** (`settings/SettingsRoute.kt`). Il modello attuale e il marchio si calcolano anche per la
    pagina `AI` (`SettingsPage.showsCurrentModel`), quindi la riga Modelli dice per esempio «Qwen 3.8 27B · Groq»
    col logo Qwen, come l'indice.
13. **«Questa chat»** (`settings/ModelOverview.kt`, `chat/ExactModelPicker.kt`). Nella pagina Modelli l'etichetta
    della scelta è «Questa chat · prossimi invii» (senza chat aperta resta «Prossima chat»); «Ultima risposta» ha
    sopra «In questa chat»; la nota del selettore dice «La scelta vale per questa chat e anche per le nuove».
14. **Marchi** (`theme/AriaBrands.kt`). Una tabella di produttori (anthropic, qwen, openai, meta-llama, deepseek,
    mistralai, x-ai, moonshotai, minimax, z-ai, perplexity, nvidia, microsoft, cohere) vince sul nome; `google/`
    sceglie fra Gemma, Gemini e il logo Google; con un'organizzazione sconosciuta decide il nome; `openrouter/`
    e `groq/` contano solo se il nome non dice niente.
15. **«Selezionato» una volta** (`chat/ExactModelPicker.kt`, `chat/ComposerMenus.kt`). Nel selettore l'icona di
    spunta non ha più descrizione (lo stato `selected` della riga basta). Nel menu rapido le righe con `checked`
    sono scelte: `selected` e ruolo `RadioButton`, niente più icona «Attivo». Vale anche per le righe degli
    strumenti del «+», che usano la stessa `MenuRow`.
16. **Permesso dopo la rotazione** (`settings/PermissionsSettings.kt`). `asked` è `rememberSaveable`.
17. **Modello scelto e domanda dopo**: prova in `ChatPageTest` (§ 18.3).

### 18.3 Prove aggiunte o cambiate

`feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/`:

- `chat/HistoryRetryTest` (nuova, 3): `historyPageHoldsTheCountdownAndBackResumesIt` (punto 1, con la pila
  Home → Conversazioni di `FluidNavHost`), `anotherChatFromHistoryStopsIt`, `settingsStillStopIt`.
- `chat/ComposerPopoverTest` (+5): `keyboardRaisedDraftStaysVisibleUnderShortenedPanel` (punto 3: orizzontale
  640×340 dp, quattro righe, barra alzata a 100 dp dall'alto, «+» e contesto), `panelsCloseWhenTheChatChanges`
  (punto 2), `plusSaysItClosesAndTabEntersTheMenu` (punto 4), `quickSecondTapOnSendDoesNotStopTheQuestion`
  (punto 6), `wholeBarTintsWhenThereIsSomethingToSend` (punto 7: colore della capsula vuota, con testo, coi
  soli allegati e di nuovo vuota). `assertPageVisible` accetta le due etichette del «+».
- `chat/ChatPageTest` (+3, una cambiata): `otherChatFromHistoryOpensItWithoutTheDraft` (punto 7),
  `editingSurvivesARealTripToSettings` (punto 7: matita sull'ultima domanda, impostazioni, Indietro, invio →
  `Anchor.Edit(100)` col testo corretto), `modelChosenInPickerIsUsedByTheNextQuestion` (punto 17: menu in alto,
  scelta, invio → `modelPolicy` del modello scelto); `modelAtTopOpensQuickMenu` controlla anche i 48 dp e il
  tocco nel dp sopra il disegno (punto 5).
- `chat/UiCorrectionsTest` (+3, due cambiate): `quickMenuRespectsFreeOnly` (punto 10), `pickerSaysSelectedOnce`
  (punto 15); `quickMenuProtectsVision` cerca lo stato `selected` invece di «Attivo»;
  `preparingRequestShowsFeedbackAndCanStopWithoutConsumingDraft` preme Stop dopo `STOP_GUARD_MS`. Con `8101918`:
  `quickMenuRespectsFreeOnly` controlla anche il foglio completo (nota del filtro, niente modelli a pagamento), e
  `noFreeModelOpensModelSettings` tocca «Nessun modello gratuito» e si aspetta «Gestisci modelli» col foglio chiuso.
- `settings/SettingsCorrectionsTest` (nuova, 5): `searchIgnoresFillerWordsAndRanksByMatches` e
  `searchFieldShowsTheRightPage` (punto 11), `aiStatusShowsCurrentModel` (punto 12), `lobeIconsLicenceIsShown`
  (punto 8), `askedPermissionSurvivesRotation` (punto 16, con `StateRestorationTester` e un registro dei
  risultati finto).
- `theme/AriaBrandsTest` (+2): `knownOwnerWinsOverModelName` (punto 14), `logosAreSmallLosslessWebp` (punto 9,
  legge l'intestazione VP8L: 96×96, trasparenza).

**Rosso prima della correzione.** Con il comportamento vecchio rimesso a mano nei file (riprovo, tre file
riportati a `02f1e54`, chiavi dei pannelli, etichetta del «+», guardia dello Stop, filtro dei gratuiti, spunte,
pagina `AI`) il lotto `pampai-correzioni-rosso` ha dato 11 fallite su 41, tutte quelle attese:
`historyPageHoldsTheCountdownAndBackResumesIt`, `panelsCloseWhenTheChatChanges`,
`plusSaysItClosesAndTabEntersTheMenu`, `quickSecondTapOnSendDoesNotStopTheQuestion`,
`keyboardRaisedDraftStaysVisibleUnderShortenedPanel`, `quickMenuProtectsVision`, `pickerSaysSelectedOnce`,
`quickMenuRespectsFreeOnly`, `aiStatusShowsCurrentModel`, `askedPermissionSurvivesRotation`,
`knownOwnerWinsOverModelName`. Senza rosso eseguito: ricerca, licenza, loghi, tocco da 48 dp e le prove del
punto 7 (scritte dopo la correzione o su comportamenti già giusti: la tinta, l'altra chat, la modifica, il
modello scelto). Per ricerca, licenza, loghi e 48 dp il fallimento sul codice di prima è dedotto dalla lettura
(per esempio «cambio modello» non trovava niente perché ogni parola doveva essere nell'indice), non eseguito.

### 18.4 Suite completa

Lotto `pampai-correzioni-suite-2` sul commit `1a0dafa`, con due lavoratori: `:core-assistant:testDebugUnitTest
:feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleProva
:app:lintVitalProva`. Il runner ha registrato `FINE` con esito PASS in 384 s; log in
`D:\pampai-build\aria-android\pampai-correzioni-suite-2.log`. Numeri dai riepiloghi XML:

| Modulo | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|
| core-assistant | 1.033 | 0 | 0 | 0 |
| feature-assistant | 481 | 0 | 0 | 0 |
| app | 130 | 0 | 0 | 0 |
| **Totale** | **1.644** | **0** | **0** | **0** |

Il primo lancio della stessa suite (`pampai-correzioni-suite`, stesso commit) era fallito per una sola prova di
`core-assistant`, che queste correzioni non toccano: `ResearchSchedulerTest.applicationOwnedObserverReconciles…`
con `FileNotFoundException … aria_research_schedule.preferences_pb (Impossibile accedere al file. Il file è
utilizzato da un altro processo)`, cioè un file di DataStore nella cartella temporanea di Robolectric ancora
aperto da un'altra prova (Windows). Rilanciata la suite intera con `--continue`, è passata. La segnalo come prova
instabile su Windows.

| Variante | SHA-256 dell'APK |
|---|---|
| debug (`app/outputs/apk/debug/app-debug.apk`) | `9B611C3F446AF64FEC82C7D0A204513FA07032053A4124C6CF0DAFBF76BC7742` |
| prova, R8 (`app/outputs/apk/prova/app-prova.apk`) | `90CE9B9D36703C907E6240F82C5760DD774F9377BB2EBFED4336D64D67E5268C` |

I due APK stanno nella cartella di build del worktree (`D:\pampai-build\aria-android\app\outputs\apk\`); le
cartelle `consegna-*` non sono state toccate. Non li ho installati da nessuna parte.

### 18.5 Punti aperti

- **Ordine di TalkBack del menu «+»** (punto 4). Il contenuto del pannello vive nell'host dei modali alla
  radice: `traversalIndex` ordina solo dentro uno stesso gruppo, quindi per metterlo subito dopo il «+»
  bisognerebbe spostare il pannello nell'albero del composer, cioè rifare il menu o cambiare l'host dell'engine.
  Fatto: l'etichetta di chiusura e il Tab dalla tastiera. Da chiedere all'engine, se serve: un modo per dare al
  contenuto di `FluidGlassModalPortal` un posto nell'ordine di lettura vicino all'origine
  (`engine-ui/.../fluid/FluidGlassModal*`).
- **Spazio minimo del pannello** (punto 3). *Corretto nel giro 2 (verifica 2, nota 3): il conto di prima era
  sbagliato.* Il pannello resta alto almeno 56 dp e copre la barra quando il suo bordo alto sta sotto circa
  `statusTop` + 16 + 8 + 56 = `statusTop` + 80 dp, cioè circa 104 dp con una barra di stato di 24 dp. Il verbale
  stima quel bordo a 60–90 dp: è **sotto** la soglia, e nel caso del verbale (S25 in orizzontale, tastiera, quattro
  righe) il pannello copriva circa 15 dp della barra. Prima confrontavo il bordo della barra con lo spazio sopra la
  barra. Anche la prova non arrivava al caso: alzava la barra a 100 dp senza barra di stato (`safeTop` = 16 dp),
  quindi lo spazio era di 76 dp e il minimo di 56 dp non scattava mai. Il giro 2 toglie il caso alla radice: con la
  tastiera e poco spazio il pannello aspetta che la tastiera scenda, e il campo non sale più sotto la barra (§ 18.6,
  punto 3).
- **Tocco del modello in alto** (punto 5). Il nodo è di 48 dp e la prova Robolectric tocca il dp sopra il disegno,
  ma il riquadro della barra dell'engine taglia i limiti visibili del nodo a 47 dp (`boundsInRoot`): il tocco
  arriva perché Compose non ritaglia il tocco al genitore senza un livello che ritagli. Da confermare sul
  telefono.
- **Foglio completo dei modelli con «Solo gratuiti»** (punto 10): chiuso da `8101918` per la chat e dal giro 2 per
  Impostazioni → Modelli e l'overlay (§ 18.6, punto 2).
- Niente provato su telefono, tablet o emulatore (escluso da questo incarico).

### 18.6 Giro 2: correzioni dopo la verifica 2 e il collaudo sull'emulatore

Chiude i rilievi e le note della [verifica 2](revisioni/F6b1-design-verifica2.md) e i difetti ancora aperti del
[collaudo sull'emulatore](revisioni/F6b1-design-qa-emulatore.md): D-A, D-B, D-F e le note del 200 %. Base `d093a8e`,
ramo `design/aria-minimale`. Non sono cambiati: l'engine, Room (v14), manifest e permessi,
`AskInput(strictToolExecution = true)`, il prompt di sistema (`PromptBuilder.kt`), le descrizioni degli strumenti e i
registri `Log.*`. Sono rimasti com'erano, come chiesto, anche la freccia contro il gesto Indietro, la risposta letta da
TalkBack come un blocco solo e l'ordine di TalkBack nel menu «+» (chiesto all'engine come P-74).

#### 18.6.1 Commit

| Commit | Contenuto |
|---|---|
| `9789d0b` | Accenti veri nelle frasi che si vedono (punto 5) |
| `3601515` | «Solo modelli gratuiti» anche in Impostazioni → Modelli e nell'overlay (punto 2) |
| `314e3a2` | Il riprovo si ferma se dalla cronologia l'app va in secondo piano; rotte in `chatPages` (punto 1) |
| `11f0882` | TalkBack dice il nome del modello una volta (punto 6) |
| `4b126e4` | Lo Stop appena comparso sembra in attesa (punto 7) |
| `9f14b14` | «Consenti» ha l'aspetto di un'azione (punto 9) |
| `3f88e36` | Testo al 200 %: margine dei suggerimenti e «Cerca» (punto 10) |
| `2fe0aba` | Orizzontale con la tastiera: righe del campo e pannelli che aspettano la tastiera (punto 3) |
| `41ba64f` | Il menu «+» resta aperto quando la chat nuova riceve il suo id (punto 8) |
| `a677900` | La prova del segnaposto al 200 % guarda la larghezza (punto 10, solo la prova) |
| `e24d534` | Il «+» non perde il segno né il nome dopo una rotazione (punto 4) |

`ChatComposer.kt` contiene i punti 3, 4, 5 e 8: nei commit intermedi ci sono solo le parti del punto di ciascun
commit. I commit intermedi non li ho compilati uno per uno; la suite completa gira sull'ultimo.

#### 18.6.2 Punto per punto

1. **Riprovo appeso dalla cronologia** (`PampaiRoot.kt`, `chat/ChatRoute.kt`; verifica 2, rilievo 1).
   - Le rotte Home e Conversazioni stanno in `NavGraphBuilder.chatPages`. `PampaiRoot` la usa, e le prove montano
     proprio quella (verifica 2, nota 6: non c'è più una copia di `pausedBehind` nelle prove).
   - Nella rotta Conversazioni, `HistoryStopsRetry` osserva il ciclo di vita della voce History. A `ON_STOP` chiama
     `onChatHidden(false)`, e quindi ferma il conto, tranne in due casi: una rotazione (`isChangingConfigurations`)
     e il ritorno alla chat.
   - Il conto si ferma quindi se l'app va in secondo piano dalla cronologia e se dalla cronologia si apre un'altra
     pagina. Con una rotazione resta in pausa come prima, e Indietro lo riprende.
   - Le altre pagine aperte dalla cronologia fermavano il conto già col codice di prima. Lo mostra il rosso:
     `pageOpenedFromHistoryStopsIt` passa anche senza la correzione. `FluidNavHost` tiene composta la Home sotto la
     cronologia e la toglie quando sopra si apre un'altra pagina; in quel momento `pausedBehind()` è falso. Il § 18.2,
     punto 1, era quindi sbagliato solo per il secondo piano.
2. **«Solo modelli gratuiti» ovunque** (`chat/ExactModelPicker.kt`, `settings/ModelOverview.kt`,
   `session/SessionOverlay.kt`, `session/SessionController.kt`, `core-assistant/.../runtime/ModelSelection.kt`;
   rilievo 2).
   - Il menu rapido e il foglio completo usano una sola regola, `offeredModels(options, settings, catalogues)`, e una
     sola frase, `FREE_ONLY_NOTE`.
   - In `ExactModelControl` le impostazioni non sono più facoltative.
   - Impostazioni → Modelli passa `state.settings`.
   - L'overlay passa le impostazioni del runtime (`SessionController.aiSettings`) e i cataloghi
     (`ModelSelection.catalogues`). In `core-assistant` c'è una sola riga nuova, che espone un flusso già esistente.
3. **Orizzontale con la tastiera** (`chat/ChatComposer.kt`, `chat/ContextRing.kt`; D-B, catture 56 e 57; verifica 2,
   nota 3).
   - Il campo mostra al massimo le righe che stanno tutte sotto la barra in alto; il resto della bozza scorre dentro il
     campo. `fieldLinesUnderBar` misura lo spazio fra il fondo del composer e la riga dei tasti della barra, più 8 dp
     di aria, e toglie i 24 dp dei margini del campo. Il fondo del composer sta sopra la tastiera e non dipende dalle
     righe. Il risultato va da 1 a 4 righe.
   - Il riferimento è la riga dei tasti (`FluidScreenDefaults.topBarHeight()`), non la fine del velo
     (`topOverlayInset`), che sta circa 62 dp più in basso: in orizzontale, col velo, non starebbe nessuna riga.
     *Cambiato nel giro 3 (verifica 3, rilievi 1 e 2):* il riferimento ora è la fine del velo, con le pillole contate,
     e si accetta una riga sola (§ 18.7, punti 1 e 2).
   - **Soglia: 240 dp.** Con la tastiera aperta e meno di 240 dp fra la barra e il composer, il «+» e l'anello del
     contesto prima chiudono la tastiera, poi aprono il pannello quando è scesa (dopo al massimo 600 ms).
     - Perché 240: il menu intero è alto circa 300 dp, e sotto i 240 dp diventava la striscia da scorrere della cattura
       57.
     - In verticale su un telefono, con la tastiera aperta, lo spazio supera i 400 dp, e il pannello si apre subito come
       prima.
4. **Il «+» senza segno dopo una rotazione** (`chat/ChatComposer.kt`; D-A). La causa viene dalla lettura dell'engine:
   Robolectric non la riproduce (vedi § 18.6.3).
   - Il contenuto di un tasto di vetro passa da `glassContentFade`. Se il tasto ha un `GlassInk`, l'alfa è
     `currentIntensity() * adaptiveState.inkAlpha()` (`GlassMaterial.kt`, `contentAlpha`), anche quando il vetro non
     lega quell'inchiostro.
   - ~~Il «+» sta sulla capsula del composer e campiona il materiale che lei pubblica.~~ *Corretto nel giro 3 (verifica
     3, rilievo 4).* Nel modo in linea, l'unico che la chat usa (`inlineField = true`), il «+» sta **accanto** alla
     capsula, non sopra: `ChatInputRow` gli passa la pila della pagina (`backdrop`), non `controlBackdrop`. Non campiona
     il materiale della capsula e non diventa annidato su di lei: è un vetro radice, con la sonda, che gira chiaro o
     scuro secondo cosa passa dietro (`GlassMaterial.kt`, `probes`).
   - Quindi la strada descritta qui sotto, cioè l'annidamento dopo la pubblicazione della capsula
     (`GlassLiquidPanels.publish`) e `ink.unbind()` a metà giro, **non vale per il «+» della chat**. Resta vero che il
     contenuto prende `currentIntensity() * inkAlpha()` e che, se `GlassInkContent` non annota più il lato composto
     (`noteComposedInk`), `inkAlpha()` resta a zero (`FluidGlassAdaptive.kt`, `inkAlpha`): il segno non si disegna, e
     con lui spariva il nome, che stava sul segno. Quale strada lo fermi a zero dopo la rotazione resta da trovare:
     Robolectric non riproduce la corsa (§ 18.6.3). Il rimedio nell'app non dipende dalla causa.
   - Tornando dalla cronologia dopo una rotazione, la Home si ricompone da capo nell'attività nuova, con tempi diversi,
     e la corsa capita. Aprire il menu cambia la lettura sotto il «+» e fa ripartire il giro, che riporta l'alfa a
     uno: è quello che si vedeva nel collaudo.
   - **Correzione nell'app.**
     - Il nome sta sul tasto che si tocca (`semantics` sul suo modificatore).
     - Il segno si disegna **sopra** il vetro, non nel suo contenuto. Col menu aperto ruota come prima.
       ~~Usa l'inchiostro della capsula, lo stesso che il tasto annidato, che non gira, gli dava già.~~ *Corretto nel
       giro 3:* nel giro 2 il segno prendeva il colore del tema (`LocalContentColor` dell'overlay), e con il vetro girato
       sul lato scuro restava scuro su scuro. Dal giro 3 prende l'inchiostro che il vetro dà al suo contenuto (§ 18.7,
       punto 4).
     - Una differenza a vista: premendo, il vetro cresce e si sfoca come prima, ma il segno resta della sua misura.
   - Cosa servirebbe all'engine: § 18.6.5.
5. **Accenti** (24 file, 47 righe, in `feature-assistant` e `core-assistant`).
   - Le frasi che si vedono hanno gli accenti veri: «è», «più», «già», «così», «perché», «Sì», «lunedì»,
     «disponibilità».
   - Restano com'erano, di proposito:
     - le frasi che vanno al modello: risultati e descrizioni degli strumenti, `PromptBuilder`, `PreRouter`,
       `CalcTools`, e la `label` del Non disturbare in `PermissionGate`, che finisce solo nel testo per il modello;
     - le parole confrontate con ciò che arriva (i `si'` in ingresso);
     - `Dates.longDay` e i commenti.
   - *Aggiunto nel giro 3 (verifica 3, rilievo 5).* Un'etichetta cambiata arriva anche al modello, ed è voluto:
     «dal lunedì al venerdì» (`core-assistant/.../reminders/Reminders.kt:50`, `ReminderRepeat.WEEKDAYS`) si vede nella
     pagina dei promemoria (`memory/RemindersRoute.kt:104`) ed entra nel risultato degli strumenti dei promemoria
     (`tools/device/ReminderTools.kt:46` per `promemoria_crea` e `:65` per `promemoria_elenco`). L'accento vero va bene
     anche lì: il testo è UTF-8 e il modello lo legge.
   - Nessuna prova confrontava le frasi vecchie, e `app/src/main` non ne aveva.
   - Nell'engine le righe di stringa con l'apostrofo al posto dell'accento sono 312. L'elenco completo è in
     [F6b1-giro2-engine-apostrofi.txt](F6b1-giro2-engine-apostrofi.txt); quelle che l'utente può vedere sono nel
     § 18.6.5.
6. **TalkBack dice il modello una volta** (`chat/AssistantControls.kt`; D-F, cattura 141). Il comando del modello ha
   `clearAndSetSemantics` con «Modello: <nome>», ruolo pulsante e tocco. Il nome resta disegnato, ma non si aggiunge
   più alla descrizione.
7. **Stop nei primi 400 ms** (`chat/AssistantComposer.kt`; nota 5).
   - Per i 400 ms in cui ignora i tocchi (`STOP_GUARD_MS`), lo Stop comparso al posto di Invio è disegnato al 45 %
     (`STOP_WAITING_ALPHA`); poi torna pieno.
   - La prova legge lo stato dalla semantica (`StopWaiting`).
   - Nessuna vibrazione e nessun annuncio in più.
8. **Menu «+» e chat nuova** (`chat/ChatComposer.kt`; nota 4).
   - Il menu e l'anello si chiudono solo passando da una conversazione esistente a un'altra (`ChatSwitch`).
   - Quando la chat nuova riceve il suo primo id, la chiave non cambia: il menu aperto mentre la domanda si prepara
     resta aperto.
9. **«Consenti» come azione** (`settings/PermissionsSettings.kt`, riga Microfono).
   - Nella riga di un permesso ancora da chiedere, «Consenti» sta a destra, in `labelLarge` seminegrassetto e col
     colore d'accento (`colorScheme.primary`).
   - «Gestisci», per i permessi già negati, resta il testo grigio di prima.
10. **Testo al 200 %** (catture 121 e 126).
    - **Suggerimenti della chat vuota** (`chat/ChatMessages.kt`). La capsula è alta almeno una riga di `bodyMedium`
      più 20 dp, quindi a ogni dimensione del testo restano 10 dp sopra e 10 sotto. Al 200 % la capsula Compact, alta
      40 dp, era alta quanto la riga, e il testo toccava il bordo. La cattura 121 mostrava questo, non un margine
      laterale.
    - **Ricerca nelle impostazioni** (`settings/SettingsRoute.kt`). Dal 130 % il segnaposto è «Cerca».

#### 18.6.3 Prove, rosso e verde

Prove nuove, in `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/`:

- `chat/HistoryRetryTest`, riscritta sulle rotte di `chatPages` (7 prove). Prove nuove:
  - `newChatFromHistoryStopsIt` tocca davvero «Nuova chat»;
  - `pageOpenedFromHistoryStopsIt`;
  - `backgroundFromHistoryStopsIt`: `CREATED` e poi `RESUMED`, Indietro, il conto è `null` e niente invii;
  - `rotationOnHistoryKeepsTheHold`.

  Indietro passa dall'`OnBackPressedDispatcher`. `ChatPageTest` usa anche lei `chatPages`.
- `chat/FreeOnlyEverywhereTest` (3 prove):
  - `offeredModelsHidesOnlyPaidOpenRouterModels`;
  - `modelSettingsCatalogueHidesPaidModels`;
  - `overlayCatalogueHidesPaidModels`, con un `SessionController` vero sopra un runtime simulato.
- `chat/ComposerLandscapeKeyboardTest`, a 800×400 dp in orizzontale (5 prove):
  - `linesThatFitUnderTheBar`;
  - `longDraftStaysUnderTheBar`;
  - `plusWithKeyboardAndLittleRoomLowersTheKeyboardFirst` e
    `contextRingWithKeyboardAndLittleRoomLowersTheKeyboardFirst`: una tastiera finta conta le chiusure, poi il
    pannello deve essere alto almeno 200 dp;
  - `portraitWithKeyboardOpensRightAway`.

  Il supporto comune sta in `chat/ComposerTestHost.kt`.
- `chat/PlusAfterRotationTest` (2 prove):
  - `plusNameAndSignLiveOutsideTheGlassContent`: il nome sta sul nodo che si tocca, e il segno non discende dal tasto;
  - `plusKeepsItsSignAfterRotationWithHistoryOpen`: l'attività viene ricreata davvero, e si contano i pixel scuri del
    segno prima e dopo.
- `chat/ModelControlTalkBackTest`: `modelControlSaysTheNameOnce`.
- `chat/StopGuardLookTest`: `stopLooksInactiveWhileItIgnoresTaps`.
- `chat/PlusMenuChatKeyTest`:
  - `chatSwitchCountsOnlyExistingConversations`;
  - `menuStaysOpenWhenTheNewChatIsSaved`: da nessun id a 5 il menu resta aperto, da 5 a 6 si chiude.
- `settings/PermissionActionTest`: `allowLooksLikeAnAction`, che legge il colore e il peso dal testo disegnato.
- `chat/LargeTextRoundTwoTest`, al 200 %:
  - `suggestionsBreatheAtDoubleText`: almeno 8 dp sopra e sotto;
  - `settingsSearchPlaceholderFitsAtDoubleText`.

Prove cambiate:

- `UiCorrectionsTest` e `ModelOverviewTest`: passano le impostazioni a `ExactModelControl`.

**Rosso prima della correzione.** Ho rimesso a mano il comportamento di prima nei punti toccati:
- l'osservatore della cronologia senza effetto;
- il foglio di Impostazioni → Modelli e quello dell'overlay senza filtro;
- quattro righe fisse e i pannelli che si aprono subito;
- la chiave del menu uguale all'id;
- la semantica semplice del modello;
- lo Stop senza attesa;
- «Consenti» grigio come prima;
- il segnaposto lungo;
- i suggerimenti senza altezza minima.

Lotti `pampai-giro2-1c-rosso`, `pampai-giro2-1d-rosso` e `pampai-giro2-3-rosso-piu`. Il primo ha dato 12 fallite su 23.
Fallite per il motivo atteso:

- `ComposerLandscapeKeyboardTest`:
  - `longDraftStaysUnderTheBar`: il campo cominciava a 38 dp, sotto la barra che finisce a 46 dp;
  - `plusWithKeyboardAndLittleRoomLowersTheKeyboardFirst` e
    `contextRingWithKeyboardAndLittleRoomLowersTheKeyboardFirst`: nessuna chiusura della tastiera.
- `HistoryRetryTest.backgroundFromHistoryStopsIt`: il conto restava a 70 s, in pausa.
- `LargeTextRoundTwoTest`, tutte e due:
  - 5 dp sopra e sotto il testo del suggerimento;
  - «Cerca nelle impostazioni» invece di «Cerca».
- `ModelControlTalkBackTest`: il nome era ancora nel testo unito.
- `PlusMenuChatKeyTest.menuStaysOpenWhenTheNewChatIsSaved`: il menu si chiudeva da nessun id a 5.
- `StopGuardLookTest`: lo Stop non sembrava in attesa.
- `PermissionActionTest`: «Consenti» era grigio, non col colore d'accento.

Nello stesso lotto, tre risultati sbagliati dipendevano dalle prove o dal rosso. Li ho corretti e rifatti nel lotto
`pampai-giro2-1d-rosso`:

- Le due prove dei fogli dei gratuiti passavano anche nel rosso. Il rosso passava `AiSettings()`, che ha il filtro
  acceso di serie. Rifatte col filtro spento, cadono tutte e due: il modello a pagamento compare nel foglio.
- `offeredModelsHidesOnlyPaidOpenRouterModels` usava `AiSettings()` per dire «filtro spento». Ora lo spegne davvero.
- `PlusAfterRotationTest` cadeva per un problema della prova. Con la chat vuota, in grafica vera, `FluidFollowBottom`
  scorreva durante la misura; ora la prova mette due messaggi. Dopo `recreate()`, la `ComposeView` rimessa a mano non
  ritrovava la pila della navigazione; ora la prova la salva e la restituisce (`saveState`/`restoreState`), come fa
  il sistema.

Nel rosso del punto 4 (`pampai-giro2-3-rosso-piu`, solo il blocco del «+» com'era prima):

- `plusNameAndSignLiveOutsideTheGlassContent` cade, perché il nome stava sul segno e non sul tasto;
- `plusKeepsItsSignAfterRotationWithHistoryOpen` **passa**. Robolectric non riproduce la corsa del punto 4, cioè la
  sonda del vetro e i tempi di pubblicazione della capsula. Quella prova resta come guardia della ricreazione vera.

Passano anche sul codice di prima, e restano come guardie:

- `linesThatFitUnderTheBar` (unità pura) e `portraitWithKeyboardOpensRightAway`;
- `chatSwitchCountsOnlyExistingConversations` (classe nuova);
- in `HistoryRetryTest`:
  - `historyPageHoldsTheCountdownAndBackResumesIt`, `anotherChatFromHistoryStopsIt`, `settingsStillStopIt`,
    `rotationOnHistoryKeepsTheHold`;
  - `newChatFromHistoryStopsIt`, perché `newConversation` ferma già il conto;
  - `pageOpenedFromHistoryStopsIt` (punto 1).

**Verde.** Lotto `pampai-giro2-2-verde`: le prove nuove, più quelle che toccano le stesse parti (`ComposerPopoverTest`,
`ChatPageTest`, `UiCorrectionsTest`, `ModelOverviewTest`, `LargeTextFixesTest`, `ContextRingUiTest`,
`SettingsCorrectionsTest`, `SessionAdmissionTest`, `ExperienceArchitectureTest`). 112 prove, 2 fallite, tutte e due per
colpa delle prove:

- `ModelOverviewTest.toolbarNamesFourModelFamiliesIndependentlyOfTheirProviders`. Prima il comando non riceveva
  impostazioni (`null`, cioè nessun filtro). Io gli passavo `AiSettings()`, che filtra, e i due modelli di OpenRouter
  sparivano. Ora la prova, e le sette chiamate di `UiCorrectionsTest`, passano il filtro spento: è lo stesso
  comportamento di prima.
- `settingsSearchPlaceholderFitsAtDoubleText`. Il campo di ricerca dell'engine ha un'altezza sua; con il 200 % lineare
  di Robolectric la riga sfora in altezza, e Compose segna come ellittica anche «Cerca». Ora la prova confronta solo la
  larghezza: è quella dei puntini della cattura 126.

Ricontrollate nel lotto `pampai-giro2-3-rosso-piu`: `ModelOverviewTest` (6 su 6) e `UiCorrectionsTest` (17 su 17)
sono verdi. La prova del segnaposto corretta gira con la suite completa.

#### 18.6.4 Suite completa

Lotto `pampai-giro2-suite` sul commit `e24d534`, con due lavoratori: `:core-assistant:testDebugUnitTest
:feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleProva
:app:lintVitalProva`. Il runner ha registrato `FINE` con esito PASS in 765 s (`BUILD SUCCESSFUL in 12m 44s`), al primo
lancio: questa volta `ResearchSchedulerTest` non è caduta. Log in `D:\pampai-build\aria-android\pampai-giro2-suite.log`.
Numeri dai riepiloghi XML, tutti scritti da questo lancio:

| Modulo | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|
| core-assistant | 1.033 | 0 | 0 | 0 |
| feature-assistant | 503 | 0 | 0 | 0 |
| app | 130 | 0 | 0 | 0 |
| **Totale** | **1.666** | **0** | **0** | **0** |

In `feature-assistant` sono 22 prove in più rispetto al § 18.4: 21 del giro 2 e `noFreeModelOpensModelSettings` di
`8101918`.

| Variante | SHA-256 dell'APK |
|---|---|
| debug (`app/outputs/apk/debug/app-debug.apk`) | `EF292BE7E29D7BD5B3A53F1F4CF8385E11F968BC1517F0CFBC03B922EA824602` |
| prova, R8 (`app/outputs/apk/prova/app-prova.apk`) | `37D8594AB18DB17E788022AA3CFE5313BC542250AB23EF46B87706700006CB5A` |

I due APK stanno nella cartella di build del worktree (`D:\pampai-build\aria-android\app\outputs\apk\`). Non li ho
installati da nessuna parte, e le cartelle `consegna-*` non le ho toccate.

#### 18.6.5 Per l'engine

- **Inchiostro di un tasto annidato** (punto 4). Ho letto queste parti:
  - `engine-ui/.../fluid/GlassMaterial.kt`, `contentAlpha`;
  - `FluidGlassAdaptive.kt`: `inkOnDark` (riga 519), `composedInkOnDark` (583), `inkAlpha` (631–645) e
    `GlassInkContent` (1476–1496).

  Due rimedi possibili:
  - finché `probes` è falso (vetro annidato, o ospitato da un vetro adattivo), `contentAlpha` non usa
    `adaptiveState.inkAlpha()`;
  - oppure `GlassInk.unbind()` riallinea lo stato: lato composto uguale a quello dell'inchiostro, o giro fermato.

  Con un rimedio nell'engine il «+» può tornare un tasto normale, col segno nel contenuto. Anche gli altri tasti di
  vetro sopra un pannello che pubblica il suo materiale corrono lo stesso rischio.

  *Nota del giro 3:* il «+» della chat non è annidato (§ 18.6.2, punto 4, corretto). I due rimedi restano utili per i
  tasti annidati; per il «+» la strada che ferma `inkAlpha()` a zero dopo la rotazione è ancora da trovare (§ 18.7.5).
- **Frasi dell'engine con l'apostrofo che l'utente può vedere** (punto 5):
  - `engine-ai/.../orchestrator/AiDiagnosticsLog.kt:45`: «non c'e' piu'»;
  - `engine-ai/.../speech/SpeechCapture.kt:118, 139, 146`: «il microfono non e' partito», «la lettura del microfono
    e' fallita», «il microfono non manda piu' niente»;
  - `engine-ai-bridge/.../bridge/AiToolClient.kt:83, 84, 93`: «e' una build di sviluppo?», «non espone piu' i tool»,
    «non risponde piu'»;
  - `AiToolHostProvider.kt:198, 222`: «non e' pronta», «l'app e' stata riavviata?»;
  - `RemoteTools.kt:148, 156`: «il lavoro e' fallito», «non e' finito in tempo»;
  - `engine-ui/.../fluid/output/FluidPdf.kt:607, 610`: «Il documento e' troppo lungo…»;
  - `FluidShareImage.kt:133`: «Il PNG non si e' scritto».

  Le altre righe dell'elenco sono testi per il modello, registri e messaggi interni.

#### 18.6.6 Punti aperti

- **Punto 4: la causa viene dalla lettura, non da un'esecuzione.** Robolectric non riproduce la corsa (§ 18.6.3).
  Il rimedio nell'app non dipende dalla corsa: il nome e il segno non stanno più nel contenuto del vetro. Da vedere sul
  telefono:
  - ruotare con «Conversazioni» aperta e tornare con Indietro;
  - premere il «+»: il segno non cresce più insieme al vetro.

  Il rimedio vero è nell'engine (§ 18.6.5). Con quello, il «+» può tornare un tasto normale.
- **Punto 3: la soglia di 240 dp è una mia scelta.** Va confermata sul telefono in orizzontale, con la tastiera e una
  bozza lunga. Chiudere la tastiera prima del pannello sposta il composer in basso: lo si vede, ma il pannello si apre
  intero.
- **Punto 7.** Il 45 % è una mia scelta. Non c'è né vibrazione né annuncio di rifiuto: la verifica 2 li proponeva in
  alternativa, e restano da decidere al collaudo.
- **Punto 10.** Il campo di ricerca dell'engine resta alto quanto prima. Con il 200 % lineare la riga sfora in altezza;
  sull'emulatore, nella cattura 126, il testo si leggeva intero. Non l'ho misurato sul telefono.
- **Ordine di TalkBack nel menu «+»**: resta aperto, chiesto all'engine come P-74.
- Niente è stato provato su telefono, tablet o emulatore: era escluso da questo incarico.

### 18.7 Giro 3: correzioni dopo la verifica 3

Chiude i rilievi della [verifica 3](revisioni/F6b1-design-verifica3.md): i due da correggere (1 e 2, il resto di D-B) e
le note 3–7. Base `713753e`, ramo `design/aria-minimale`. Non sono cambiati: l'engine, Room (v14), manifest e permessi,
`AskInput(strictToolExecution = true)`. Percorso base dei file: `feature-assistant/src/main/kotlin/dev/pampa/pampai/
feature/assistant/`; le prove sono in `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/`.

#### 18.7.1 Commit

| Commit | Contenuto |
|---|---|
| `22e804d` | In orizzontale con la tastiera campo e pillole restano fuori dal velo della barra (punti 1 e 2) |
| `5c0d0c0` | Il menu «+» e i pannelli si chiudono anche passando a una chat nuova (punto 3) |
| `5108a9b` | Un pannello solo se si toccano «+» e anello mentre si aspetta la tastiera, con le prove dei 600 ms e della tastiera fisica (punto 5) |
| `937e8d6` | Il segno del «+» prende l'inchiostro del suo vetro (punto 4) |
| `f046fc9` | Prove della rotazione con la cronologia aperta e dell'overlay col filtro spento (punto 5, solo prove) |
| `58dc309` | Il commento di `HistoryLayoutEffect` torna sopra la sua funzione (punto 6) |
| `884415c` | Due prove allineate al giro 3 (`ComposerPopoverTest`, `PlusSignInkTest`) |
| (questo) | Il report: § 18.6.2 corretto ai punti 3, 4 e 5, § 18.6.5 con una nota, e questo § 18.7 |

`ChatComposer.kt` contiene i punti 1, 3, 4 e 5: ogni commit ha solo le righe del suo punto. Anche
`ComposerLandscapeKeyboardTest.kt` è diviso: la prova pura delle righe va col punto 1, le tre prove nuove col punto 5. I
commit intermedi non li ho compilati uno per uno; la suite completa gira sull'ultimo commit di codice.

#### 18.7.2 Punto per punto

1. **Il campo sotto il velo** (`chat/ChatComposer.kt`; verifica 3, rilievo 1; D-B).
   - Le righe del campo si contano dal **fondo del velo** della barra, `FluidScreenDefaults.topOverlayInset()`, non più
     dalla riga dei tasti (`topBarHeight()` + 8 dp). È il valore pubblico che l'engine dà proprio ai pezzi dell'overlay
     che stanno in alto (`engine/.../FluidScreen.kt:851-870`). L'aria di 8 dp non serve più: alla fine del velo la pagina
     è già nuda, e il campo ha i suoi 12 dp di margine sopra il testo.
   - `fieldLinesUnderBar` è diventata `fieldLinesBelowVeil(composerBottom, veilBottom, pills, fieldPadding, line)`: da 1 a
     4 righe. Il fondo del composer non dipende dalle righe, quindi niente giri.
   - Il velo vale 46 + 64,4 = 110,4 dp senza barra di stato: è quello che la prova legge dall'engine in Robolectric. Il
     KDoc di `topOverlayInset` dice 61,6 dp, cioè 1,4 altezze di un tasto da 44 dp; i tasti ora sono da 46 dp, e 1,4 × 46
     = 64,4 dp. Vedi § 18.7.6.
   - **Cosa conta: la riga che si scrive resta leggibile.** Con spazio, il campo intero sta sotto il velo. Senza spazio
     neanche per una riga, il campo ne tiene una (il minimo, come chiesto) e il resto della bozza scorre dentro: vedi
     sotto il caso del telefono in orizzontale, che resta aperto (§ 18.7.5).
2. **Le pillole sopra il campo** (`chat/AssistantComposer.kt`, `chat/ChatComposer.kt`; rilievo 2).
   - `AssistantComposer` ha `onPillsHeight`: dice l'altezza della riga delle pillole («Preparo la richiesta…»,
     «Modifico il messaggio», gli allegati con la «×», lo strumento scelto, «Aggiungi una chiave»), compresi gli 8 dp fra
     le pillole e il campo, e zero quando la riga sparisce (`DisposableEffect`).
   - La chat la toglie dallo spazio sotto il velo prima di contare le righe: se non c'è posto, il campo perde righe e le
     pillole restano. Le pillole dipendono solo dalla larghezza, quindi anche qui niente giri.
3. **Il menu «+» passando a una chat nuova** (`chat/ChatComposer.kt`, `ChatSwitch`; rilievo 3).
   - La chiave cresce a ogni cambio di chat, compreso da un id a nessuno (da una conversazione a una chat nuova).
   - Resta uguale in un caso solo: da nessun id a un id, cioè la chat nuova che riceve il suo primo id. Così menu e
     anello restano aperti quando la domanda si prepara nella chat nuova, come nel giro 2.
   - Limite: da una chat nuova a una conversazione esistente (per esempio una notifica mentre il menu è aperto) è
     anch'esso «da nessun id a un id», e il menu resta. Il brief lo chiede così; distinguere i due casi vorrebbe sapere se
     l'id è nato da un invio, cosa che il composer non sa.
4. **Il colore del segno del «+»** (`chat/ChatComposer.kt`; rilievo 4).
   - **Il vetro del «+» è adattivo.** Nel modo in linea `ChatInputRow` passa a `leading` la pila della pagina
     (`chat/AssistantComposer.kt`, `leading?.invoke(this, backdrop)`), non il materiale della capsula. La pila della pagina
     non contiene un pannello pubblicato (`glassSamplesLiquidPanel`), quindi il vetro non è annidato; non ha un ospite
     adattivo. Su Android 13 e oltre `probes = host == null && !surface.nested && glassProbeAvailable()` è vero
     (`engine/.../GlassMaterial.kt:2175`), l'inchiostro si lega alla sonda e `GlassInkContent` dà al contenuto
     `FluidGlassInkOnDark` o `FluidGlassInkOnLight` quando il vetro gira (`FluidGlassAdaptive.kt:1476-1513`).
   - **Correzione.** Il contenuto del tasto resta vuoto, ma legge `LocalContentColor`, cioè l'inchiostro che il vetro gli
     dà, e lo passa al segno (uno stato scritto in un `SideEffect`, solo quando cambia). Il segno resta sopra il vetro e
     fuori dal suo contenuto, quindi il ripiego del giro 2 per D-A vale ancora. Prima della prima composizione, e fuori da
     un vetro, il segno prende il colore del tema come prima.
   - Una differenza a vista: il contenuto del vetro sparisce e ricompare nel giro, il segno no. Cambia colore di colpo, un
     fotogramma dopo il cambio di lato (quello in cui il contenuto è trasparente).
   - La frase del § 18.6.2, punto 4, è corretta: il «+» sta **accanto** alla capsula, non sopra. Di conseguenza la causa
     di D-A scritta lì (annidamento dopo la pubblicazione della capsula) non vale per il «+» della chat; la nota è nel
     § 18.6.2 e nel § 18.6.5.
5. **Le prove che mancavano** (rilievo 6), e una correzione.
   - **Rotazione con la cronologia aperta** (`HistoryRetryTest`): l'attività si ricrea davvero, col contenuto rimesso e
     la pila della navigazione restituita, come in `PlusAfterRotationTest` (le rotte ora stanno in un `@Composable Pages`).
     `rotationThenBackgroundFromHistoryStopsIt`: dopo la rotazione l'app va in secondo piano e il conto si ferma; poi
     Indietro non lo fa ripartire. `rotationThenBackFromHistoryResumesIt`: dopo la rotazione Indietro torna alla chat e il
     conto riparte da 70 a 69.
   - **Overlay col filtro spento** (`FreeOnlyEverywhereTest.overlayCatalogueShowsPaidModelsWithTheFilterOff`): il modello
     a pagamento compare e la nota del filtro no. Poiché `SessionController.aiSettings` parte col filtro acceso, questa
     prova dimostra che le impostazioni vere del runtime arrivano all'overlay.
   - **Tastiera che non scende** (`ComposerLandscapeKeyboardTest.keyboardThatStaysUpStillOpensThePanel`): `FakeKeyboard`
     ha `lowers = false`. Dopo 600 ms il pannello si apre lo stesso; chiuso, il «+» lo riapre.
   - **Tastiera fisica** (`hardwareKeyboardOpensRightAway`): finestra di 800×260 dp, senza IME. C'è poco spazio sopra il
     composer, ma `isImeVisible` è falso: il pannello si apre subito e la tastiera non si tocca.
   - **Doppio pannello** (`plusThenRingWhileWaitingOpenOnlyTheLastPanel`). Si apriva in due: corretto in
     `rememberOpenWithRoom`. **Scelta: vince l'ultimo tocco.** Ogni richiesta annulla l'attesa di prima (`Job` ricordato
     insieme alla funzione), quindi «+» e poi anello aprono solo il pannello del contesto. Vale anche se il secondo tocco
     trova la tastiera già scesa: l'apertura immediata annulla comunque quella in attesa. L'ho scelto perché l'ultimo tocco
     è quello che la persona vuole adesso, e nessun pannello era ancora visibile.
6. **Pulizia** (rilievi 5 e 7).
   - Il KDoc «Al cambio di larghezza…» sta di nuovo sopra `HistoryLayoutEffect` (`PampaiRoot.kt`).
   - Il § 18.6.2, punto 5, ora dice che «dal lunedì al venerdì» di `Reminders.kt` arriva anche al modello, nel risultato
     di `promemoria_crea` e `promemoria_elenco`, ed è voluto.

#### 18.7.3 Prove, rosso e verde

Prove nuove o cambiate:

- `chat/ComposerUnderVeilTest` (nuova, 2), a 800×440 dp in orizzontale, con `ComposerOnScreenTestHost`: il composer
  nell'overlay di una `FluidScreen` vera, con barra e velo, e il fondo del velo letto nell'overlay.
  - `draftStaysBelowTheVeil`: tastiera di 250 dp, bozza di 10 righe; il campo comincia dopo il velo, ha almeno una riga, e
    la bozza resta intera.
  - `editingPillStaysBelowTheVeilAndCancels` (800×480 dp): con «Modifico il messaggio» la pillola e il campo stanno sotto
    il velo, e un tocco vero sulla pillola (dalla radice, `performTouchInput { click() }`) annulla la modifica.
- `chat/ComposerLandscapeKeyboardTest`: `linesThatFitUnderTheBar` diventa `linesThatFitBelowTheVeil` (con le pillole); più
  le tre prove del punto 5.
- `chat/PlusMenuChatKeyTest`: `chatSwitchKeepsOnlyTheFirstIdOfANewChat` (sostituisce
  `chatSwitchCountsOnlyExistingConversations`, che fissava il comportamento sbagliato) e
  `menuClosesWhenTheConversationBecomesANewChat`; `menuStaysOpenWhenTheNewChatIsSaved` resta.
- `chat/PlusSignInkTest` (nuova, 2). Robolectric non fa girare la sonda del vetro, quindi per avere un vetro che dà al
  contenuto un inchiostro diverso dal tema la prova usa lo stile in evidenza con una tinta scura: passa dalla stessa
  `GlassInkContent` del giro. Il riferimento è un tasto di vetro uguale nello stesso tema. Il colore del segno si legge
  dalla semantica (`PlusSignInk`). Col vetro di serie il segno resta del colore del tema.
- `chat/HistoryRetryTest` (+2) e `chat/FreeOnlyEverywhereTest` (+1): vedi il punto 5.
- `chat/ComposerPopoverTest.keyboardRaisedDraftStaysVisibleUnderShortenedPanel`, cambiata: alzava la barra finché il
  suo bordo era a 100 dp, contando su quattro righe. Col punto 1 a 100 dp non ci stanno: la prova porta il fondo della
  barra a 148 dp, dove il campo ha una riga sola, e controlla ancora pannello e bozza.

**Rosso sul codice di prima.** Lotto `pampai-giro3-1-rosso`: le prove nuove su `713753e`, senza correzioni. 26 prove, 5
fallite, tutte per il motivo atteso:

- `ComposerUnderVeilTest.draftStaysBelowTheVeil`: «il campo comincia a 78.0 dp, dentro il velo che finisce a 110.4 dp»;
- `ComposerUnderVeilTest.editingPillStaysBelowTheVeilAndCancels`: «la pillola comincia a 54.0 dp, dentro il velo»;
- `PlusMenuChatKeyTest.chatSwitchKeepsOnlyTheFirstIdOfANewChat`: da 8 a nessun id la chiave restava 1;
- `PlusMenuChatKeyTest.menuClosesWhenTheConversationBecomesANewChat`: «Fotocamera» restava;
- `ComposerLandscapeKeyboardTest.plusThenRingWhileWaitingOpenOnlyTheLastPanel`: «un pannello solo expected:<1> but
  was:<2>».

Passano anche sul codice di prima, e restano come guardie: `keyboardThatStaysUpStillOpensThePanel`,
`hardwareKeyboardOpensRightAway`, `rotationThenBackgroundFromHistoryStopsIt`, `rotationThenBackFromHistoryResumesIt`,
`overlayCatalogueShowsPaidModelsWithTheFilterOff`. La strada della rotazione e quella dei 600 ms erano già giuste: mancava
solo la prova.

**Rosso a mano** (lotto `pampai-giro3-4-rosso-a-mano`), per le prove che usano cose nuove o che passavano già. Ho rimesso
a mano, nel codice nuovo, il comportamento di prima: il segno col colore del tema (`signInk = LocalContentColor.current`)
e l'overlay con `AiSettings()` al posto delle impostazioni del runtime. 6 prove, 2 fallite, quelle attese:

- `PlusSignInkTest.plusSignTakesTheInkItsGlassGivesItsContent`: «expected:<Color(1.0, 1.0, 1.0…)> but
  was:<Color(0.07, 0.07, 0.078…)>», cioè il segno scuro del tema sul vetro che dà l'inchiostro bianco;
- `FreeOnlyEverywhereTest.overlayCatalogueShowsPaidModelsWithTheFilterOff`: «il modello a pagamento compare
  expected:<true> but was:<false>».

Il codice vero è tornato subito dopo (`git checkout` dei due file, nessuna traccia nel ramo); la suite completa gira sul
codice vero.

**Verde.** Lotto `pampai-giro3-2-verde`: le classi nuove e quelle che toccano le stesse parti (`PlusAfterRotationTest`,
`ComposerPopoverTest`, `ChatPageTest`, `UiCorrectionsTest`, `ContextRingUiTest`), 90 prove, 2 fallite per colpa delle
prove:

- `ComposerPopoverTest.keyboardRaisedDraftStaysVisibleUnderShortenedPanel`: «barra alzata: 123.0 dp». È la geometria che
  il punto 1 toglie; la prova è cambiata come detto sopra.
- `PlusSignInkTest.plusSignTakesTheInkItsGlassGivesItsContent`: con la primaria come tinta, sul lato chiaro, l'engine
  sceglie un inchiostro scuro uguale a quello del tema (`Color(0.07, 0.07, 0.078)`), e il riferimento non si distingueva.
  Ora la tinta è scura.

Lotto `pampai-giro3-3-verde`, le due classi: 14 prove, 0 fallite.

#### 18.7.4 Suite completa

Lotto `pampai-giro3-suite` sul commit `884415c`, con due lavoratori: `:core-assistant:testDebugUnitTest
:feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleProva
:app:lintVitalProva`. Il runner ha registrato `FINE` con esito PASS in 536 s (`BUILD SUCCESSFUL in 8m 55s`; 219 s di
attesa in coda prima), al primo lancio. Log in `D:\pampai-build\aria-android\pampai-giro3-suite.log`.

| Modulo | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|
| core-assistant | 1.033 | 0 | 0 | 0 |
| feature-assistant | 514 | 0 | 0 | 0 |
| app | 130 | 0 | 0 | 0 |
| **Totale** | **1.677** | **0** | **0** | **0** |

- **`core-assistant` non è girato in questo lancio.** Il log dice `:core-assistant:testDebugUnitTest UP-TO-DATE`: il giro
  3 non tocca né `core-assistant` né l'engine, e Gradle ha riusato i risultati di un lancio precedente con gli stessi
  input. I 132 riepiloghi XML di quel modulo sono delle 19:33 dello stesso giorno, prima dell'inizio della suite. I
  numeri della riga sono quelli. Per lo stesso motivo `ResearchSchedulerTest` qui non è girata.
- I riepiloghi di `feature-assistant` (78) e di `app` (16) sono tutti scritti da questo lancio.
- In `feature-assistant` ci sono 11 prove in più rispetto al § 18.6.4 (503 → 514):
  - 2 in `ComposerUnderVeilTest`;
  - 3 in `ComposerLandscapeKeyboardTest`;
  - 2 in `HistoryRetryTest`;
  - 2 in `PlusSignInkTest`;
  - 1 in `FreeOnlyEverywhereTest`;
  - 1 in `PlusMenuChatKeyTest` (da 2 a 3).

Gli APK, copiati in `D:\pampai-build\aria-android\qa-design3\apk\`:

| Variante | File | Byte | SHA-256 |
|---|---|---:|---|
| debug | `app-debug-884415c.apk` | 140.403.448 | `7D52A3D454A8CC3F860A796383140C4054680712EC2AC75BDD3633DFF97A24B8` |
| prova, R8 | `app-prova-884415c.apk` | 19.211.659 | `1856602A4D75A1FAFE06547FD2AFEE5E6D3ED6EF5BCD1DF5D6B73616C7BCA52E` |

Gli originali in `D:\pampai-build\aria-android\app\outputs\apk\` hanno gli stessi SHA-256. Non li ho installati da
nessuna parte, e le cartelle `consegna-*` non le ho toccate.

#### 18.7.5 Punti aperti

- **Il telefono in orizzontale con la tastiera: il campo non può uscire tutto dal velo.** Misure dalla cattura 56
  (emulatore, 2400×1080 px a 420 dpi, cioè 2,625 px per dp): barra di stato 24 dp, riga dei tasti fino a 70 dp, velo fino
  a circa 134 dp, tastiera da 150 dp e fondo del composer a 142 dp. Sotto il velo restano circa 8 dp: non ci sta
  nemmeno il campo di una riga (48 dp).
  - Il campo tiene una riga: va da 94 a 142 dp, e la riga di testo da 106 a 130 dp, cioè da 0,78 a 1,3 altezze di tasto
    sotto la riga dei tasti. Lì, secondo il profilo dell'engine, il velo è al massimo il 5 % e la sfocatura sotto 0,2 dp
    (`GlassScrollEdgeShader.kt`: curva `Photo` e `SoftBlur`; l'engine dichiara il contrasto del testo «pieno da 0,95 H»).
    La riga che si scrive quindi si legge, ma non è «fuori dal velo». Prima del giro 2 il campo saliva fino a dietro i
    tasti.
  - Con una pillola (40 dp più 8) la pillola va da circa 46 a 86 dp: nella parte più densa del velo, accanto alla riga
    dei tasti ma non sotto i tasti (nella cattura il composer comincia a circa 90 dp dal bordo sinistro, il tasto Indietro
    finisce a 62). Si tocca, perché il velo non prende tocchi, ma si legge meno.
  - Nell'app non c'è altro margine: il composer sta sopra la tastiera, e il campo e la pillola hanno già la misura
    minima. Per toglierlo serve l'engine (§ 18.7.6). Da guardare sul telefono.
- **Punto 4: non verificato sul dispositivo.** Robolectric non fa girare la sonda: la prova usa lo stile in evidenza come
  leva. Da guardare al collaudo: il «+» con una foto scura dietro, nei due temi. La causa di D-A, dopo la correzione del
  § 18.6.2, resta da trovare; il rimedio nell'app non ne dipende.
- **Punto 3:** da una chat nuova a una conversazione esistente il menu resta aperto (vedi sopra).
- **Punto 5, la tastiera che non scende:** dopo 600 ms il pannello si apre nello spazio che c'è, quindi può tornare la
  striscia della cattura 57. È la scelta del giro 2, ora provata; nessun blocco.
- **Ordine di TalkBack nel menu «+»**: resta aperto, chiesto all'engine come P-74.
- Niente è stato provato su telefono, tablet o emulatore: era escluso da questo incarico.

#### 18.7.6 Per l'engine

- **Il velo sopra il composer con la tastiera aperta** (punto 1). L'overlay di `FluidScreen` si disegna sotto il velo
  della barra (`engine/.../FluidScreen.kt:856-857`, e `:2015`). In orizzontale con la tastiera fra la fine del velo e la
  tastiera restano pochi dp, e un composer non ci sta. Due strade possibili:
  - un modo, per la schermata, di accorciare o spegnere il velo in alto mentre l'IME è aperto (o quando l'overlay lo
    chiede);
  - oppure un posto dell'overlay disegnato sopra il velo, per i controlli che devono restare nitidi.
- **KDoc di `topOverlayInset`** (`FluidScreen.kt:851-853`), di `fluidTopBarChromeHeight` (`:2729-2730`) e di
  `GlassFadeTail` (`:797`): dicono 61,6 dp, cioè 1,4 H con tasti da 44 dp. Con `FluidScrollEdgeDefaults.ControlHeight` =
  46 dp il valore reso è 64,4 dp (la portata del profilo `Soft` è 1,4 H, `fadeTo`). Solo i commenti: il valore è quello
  giusto da usare.

### 18.8 Chiusura: verifica 4, collaudo del giro 3 e unione su `main` (12/12)

- **Verifica 4** (`revisioni/F6b1-design-verifica4.md`, Opus high): **UNISCE**, solo note. I sette rilievi della
  verifica 3 sono chiusi, tranne l'orizzontale con la tastiera sul telefono (parziale, serve l'engine).
- **Collaudo del giro 3** sull'emulatore (`revisioni/F6b1-design-qa3-emulatore.md`, APK `884415c`, 21:24–22:15):
  7 punti PASS, 2 verificati in parte (TalkBack nell'albero ma non a voce; il testo di «Solo modelli gratuiti» non si
  vede col copione, che ha solo modelli gratuiti), 2 FALLITI per la stessa causa. Nessun crash, nessun ANR, niente testo
  della chat nei registri; la variante prova (R8) funziona.
- **Limite dichiarato all'unione, D-B2.** Sul telefono in orizzontale con la tastiera aperta il velo in alto è bianco
  pieno dove sta il campo: la riga che si scrive e la pillola «Modifico il messaggio» non si vedono (la pillola si tocca
  ancora). Il «+», l'anello e la verticale vanno bene. Nell'app non c'è altro margine: è P-77 all'engine (lo strato
  dell'overlay sopra il velo dopo la R38; chiesta anche l'opzione del velo accorciato con la tastiera aperta nel delta
  piccolo con P-75 e P-76). Sull'S25 di Alessio c'è `c200040`, dove il campo andava sopra la barra: l'unione è comunque
  un passo avanti.
- **Note per la .6b2 e la .6c:**
  - D-H: subito dopo l'invio, una volta su due, il tasto a destra sfarfalla (Stop pieno, microfono per circa 300 ms, poi
    lo Stop grigio dei primi 400 ms; `qa-design3/video/p8-stop.mp4`);
  - N-12: in orizzontale la parte bassa del pannello «+» è tagliata a «Strumenti»; N-13: la goccia del cursore resta a
    tastiera chiusa; N-14: col menu aperto «Conversazioni» va toccato due volte; N-15: la risposta dopo il riprovo si
    mostra come «2/2»; N-5: strisce rosse dietro il menu «+» in tema scuro; N-1: il primo fuoco di TalkBack prende tutta
    la fascia in alto («Torna all'inizio»);
  - dalla verifica 4: il passaggio da una chat nuova a una conversazione esistente si può distinguere con
    `preparingSend` e `state.anyBusy`; le pillole a destra possono finire sotto il selettore del modello; l'attesa dei
    600 ms dentro `remember(…, bar, …)` può restare orfana se l'altezza della barra cambia; le prove della rotazione
    senza «rosso a mano» e `ComposerUnderVeilTest` senza il caso del telefono con meno di una riga.
