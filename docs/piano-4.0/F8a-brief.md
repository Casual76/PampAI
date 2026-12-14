# Brief operativo · `F12.pampai.8a · Il pop-up di Aria, rifatto`

- **Ramo:** `f12/8a-popup` (nato da `origin/main` @ `784ca511152c5446e3189f9457e12c3e54d5ceb8`)
- **Engine:** Fluid Engine `4.0.0-dev` (R38 RC completa @ `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`) — **non modificare mai `engine/`**
- **Room:** resta fermo a `PAMPAI_DB_VERSION = 15` (nessuna modifica agli schemi `7.json..15.json`)
- **Riferimenti vincolanti nel repo:**
  - `docs/piano-4.0/piano.md` (§ `F12.pampai.8a · Il pop-up di Aria, rifatto`, righe 833–878)
  - `docs/piano-4.0/richieste/P-80-modo-aria.md` (variante B «Quasi trasparente», riga 365 caratteri, contrasto ≥ 4,5:1, Samsung 92 %, D-112 / D-113, `canvas` / P1..P7)
  - `engine/engine-ime-link` (`FluidKeyboardLook`, `FluidImeLink`, `FluidImeLinkCompose`, `FluidVoiceLink`, `FluidVoiceLinkContract`, `FluidVoiceCanvas`)
  - `engine/engine-ai-ui` (`FluidDictationGlow`, `rememberFluidDictationGlowHalo`, `FluidAriaMark`, `FluidAriaState`, `AssistantState.ariaState()`)
  - `engine/engine-ui` (`FluidLiveDictationText`, `FluidLiveDictationDefaults`, `FluidLiveDictationColors`, `FluidMotion`)

---

## 1. Obiettivo e confini

Rifare il pop-up di sistema di Aria (`PampaiSession` in `:app` + `feature-assistant/.../session/`) mantenendo intatti ciclo di vita della sessione (`onPrepareShow` reindirizzamento all'app, `DataStartup` pigro, `onHide` / `onDestroy` chiusura snapshot D4 R10, `expandToApp` + `DraftHandoffs`, ritaglio/screenshot dello schermo, `onChip`, isolamento blocco schermo, PA-03 `strictToolExecution = true`, PA-06 `freeOnly`, zero pollice su/giù DC-4, zero «Pensa di più» DC-3) e introducendo:

1. **Finestra edge-to-edge non ridimensionata (`SOFT_INPUT_ADJUST_NOTHING`)** che copre la zona della tastiera e non imposta mai `filterTouchesWhenObscured` (`P-80`, vincoli #1 e #2).
2. **«Modo Aria» con Fluid Keyboard (`engine-ime-link` v1.1, variante B «Quasi trasparente»):**
   - `FluidKeyboardLook` costruito col modulo dell'engine (mai stringa a mano) con i valori esatti di `P-80-modo-aria.md`;
   - sessione vocale unica (`dev.pampa.voice=1`) su un solo microfono condiviso (`AssistantRuntime` + `DualSttEngine`), con stato e livello ≤ 20 Hz verso la tastiera;
   - dettatura nella zona trasparente dei tasti (`dev.pampa.voice.canvas` con `FluidVoiceCanvas.zoneInWindow`), parole grandi con `FluidLiveDictationText` (K-14) e tocco diretto per inserimento grezzo senza Aria (`P5`: `Listening`/`Processing` → `Done`);
   - ripiego automatico (`P4`) quando la tastiera è coprente, in incognito, con «Riduci trasparenza», fluttuante/divisa, v1.0 o non-Pampa: parole dal vivo sopra il campo nel pop-up e nessun fascio sotto la tastiera;
   - blocco schermo (`look = null`, `dev.pampa.voice=1` mantenuto, `FluidVoiceLink` muto) e chat temporanee (`IME_FLAG_NO_PERSONALIZED_LEARNING`).
3. **Fascio di luce di Aria (P-78, `FluidDictationGlow`) + fondo foglio Samsung 92 %:**
   - foglio del pop-up (e prolungamento continuo dietro l'IME con `top:0;seam:none`) al **92 %** di opacità su `under[0]` (`#E4DFF4` chiaro / `#16141F` scuro), **100 % opaco** con «Riduci trasparenza» o contrasto alto;
   - fascio `FluidDictationGlow` che sale dal basso seguendo la voce e scorre da un lato all'altro durante l'elaborazione (`processing`), **spento fino a `ceiling` (`canvasZone.topPx`)** quando la tastiera è trasparente (`P7`, sfuma nei 64 dp sotto così la barra della tastiera resta ≥ 4,5:1 sopra `under`);
   - alone/luce del campo (`AssistantComposer`) che nella fascia della barra della tastiera non esce mai dai colori `under`.
4. **La Perla viva (`FluidAriaMark`, 7 stati)** nell'intestazione del pop-up: **una sola Perla animata per finestra**, mappata direttamente da `state.ariaState()` con `level = { controller.micLevel.value.level }`, annunci TalkBack coerenti senza doppioni.
5. **Bolle di suggerimenti contestuali sopra il campo (`SessionSuggestions`):** poche (al più 3–4), utili, derivate dallo schermo in primo piano (`ScreenContextStore`) e dalle app Pampa collegate pronte (`RemoteCatalogs`, iniettato in `SessionEntryPoint` senza aprire Room), con l'icona vera dell'app (`PackageManager` con fallback vettoriale sicuro), tocco immediato (`ask(prompt)`), **sempre vuote sul blocco schermo**.
6. **Campo stile `.6c` + token `FluidMotion` in `SessionNotice` e `SessionCard`:**
   - campo inline pulito e spazioso in stile `.6c` (capsula vetro, tasto allega schermo, disco primario Invio 34 dp, microfono/stop/zitta) con `SessionModelControl` nell'intestazione (PA-06 intatto);
   - sostituzione di `fadeIn() + expandVertically()` / `fadeOut() + shrinkVertically()` nudi in `SessionNotice.kt:67-68` con i token `FluidMotion`, e rispetto di `reducedMotion` in `SessionNotice` e `SessionCard`.
7. **Markdown unico (`AriaMarkdown`):** confermare che `ResponseBody` nella sessione usa esattamente `AriaMarkdown` / `AriaMarkdownOptions` / `AriaArrival` senza duplicazioni (i blocchi personalizzati P-42 non sono ancora in R38: lasciarne nota esplicita nel report).

---

## 2. Specifiche tecniche dettagliate

### Tappa 1 · Core & Voce unica (`:core-assistant`, zero Compose / zero `engine-ime-link`)

1. **`AssistantRuntime.kt`:**
   - Aggiungere `startDictation(...)` che condivide lo **stesso `lock`, `generation`, `voiceJob`, `voiceToken`, `stt: DualSttEngine`** di `startListening(...)`, garantendo un solo microfono per processo.
   - Firma consigliata:
     ```kotlin
     fun startDictation(
       surface: Surface = Surface.SESSION,
       locked: Boolean = false,
       incognito: Boolean = false,
       onResult: (String) -> Unit,
       onNoSpeech: () -> Unit = {},
       onFailure: (AssistantFailure) -> Unit = {},
     )
     ```
   - Comportamento:
     - Se `isBusy`, non sostituire silenziosamente un turno LLM in corso (o lasciare al chiamante il controllo `isBusy` → `FluidVoiceError.Busy`; se è già in `Listening` sulla stessa superficie, il chiamante riusa l'ascolto in corso senza riaprire il microfono).
     - Quando `incognito == true`: passare `hint = null` a `stt.listen(...)`, non salvare nulla in cronologia né in memoria/vocabolario.
     - Durante l'ascolto specchia `SttState.Listening` → `AssistantState.Listening` e `SttState.Transcribing` → `AssistantState.Transcribing` su `stateFlow` (con `LiveOwner(surface, currentConversationId)`), così UI, Perla e `FluidVoiceLink` leggono lo stesso stato unico.
     - A trascrizione completata (`result != null`): pubblica `AssistantState.Idle` (se ancora nella stessa generazione) e chiama `onResult(result.text)` **senza** accodare una domanda al modello.
     - Su `InitialSilence` / `HeardNothing`: pubblica `AssistantState.Idle` (reset `stt`) e chiama `onNoSpeech()`.
     - Su `CancellationException`: resetta `stt` e propaga (stesso contratto di `startListening`).
     - Su altro errore: costruisce `AssistantFailure.of(e)`, pubblica `AssistantState.Idle` (o lascia la gestione all'overlay senza bloccare il campo) e chiama `onFailure(failure)`.
   - Mantenere intatto `startListening(...)` (voce → domanda immediata) e `stopListening()` / `cancelListening()`.

2. **Formattatore puro del testo dal vivo (`LiveDictationFormatter.kt`, in `:core-assistant` o `:feature-assistant/.../session/`):**
   - Funzione pura `append(draft: String, raw: String): String` conforme a `P-80` / `NOTE.md` (P5):
     - Fa `trim()` su `raw`; se vuoto, restituisce `draft` invariato.
     - **Mai** aggiunge punteggiatura finale (niente punti, virgole o punti interrogativi inventati).
     - Inserisce uno spazio singolo `" "` fra `draft` e il testo nuovo se `draft` non è vuoto e non termina già con uno spazio o a-capo.
     - Mette la **maiuscola iniziale** sul primo carattere alfabetico di `raw` quando `draft` è vuoto/blank oppure termina (tolti gli spazi finali) con `.`, `!`, `?` o `\n`; in mezzo a una frase preserva la scrittura così com'è.

### Tappa 2 · Contratto «Modo Aria» e contrasto (`feature-assistant/.../session/`)

1. **`AriaKeyboardLook.kt`:**
   - Costruisce il `FluidKeyboardLook` della variante B «Quasi trasparente» tramite l'API tipizzata dell'engine (mai stringa a mano):
     - `id = "aria"`
     - `mode = if (darkTheme) FluidKeyboardLook.Mode.Dark else FluidKeyboardLook.Mode.Light`
     - `bed = FluidKeyboardLook.Bed.Clear`
     - `radius = 12`
     - `bar = FluidKeyboardLook.Bar.Clear`
     - `pearl = false`
     - `tools = false`
     - `top = 0`
     - `seam = FluidKeyboardLook.Seam.None`
     - `glowBy = FluidKeyboardLook.GlowBy.App`
     - `colors = FluidKeyboardLook.Palette(under = listOf(0xFFE4DFF4, 0xFF9774F2, 0xFF5E7AF2, 0xFF49C0B7), key = 0xD9FFFFFF, fn = 0x99B4BBD3, ink = 0xFF141925, edge = 0x29141925, accent = 0xFF6A4DF5, glow = FluidKeyboardLook.Glow.Aurora)`
     - `darkColors = FluidKeyboardLook.Palette(under = listOf(0xFF16141F, 0xFF5F449A, 0xFF3B4E9A, 0xFF247F79), key = 0xB82A2C38, fn = 0xB81C1E27, ink = 0xFFFFFFFF, edge = 0x33FFFFFF, accent = 0xFF7E66FF)`
   - Funzione `lookFor(darkTheme: Boolean, locked: Boolean): FluidKeyboardLook?`: restituisce `null` quando `locked == true`, altrimenti il look sopra.
   - Espone i colori coordinati di `NOTE.md`:
     - `sheetColor(darkTheme: Boolean): Color` → `Color(0xFFE4DFF4)` / `Color(0xFF16141F)` (`under[0]`)
     - `sheetBackingColor(darkTheme: Boolean, opaque: Boolean): Color` → `sheetColor(darkTheme).copy(alpha = if (opaque) 1f else 0.92f)` (Samsung 92 %, 100 % con Riduci trasparenza / contrasto alto)
     - `liveDictationColors(darkTheme: Boolean): FluidLiveDictationColors`:
       - light: `ink = Color(0xFF141925)`, `accent = Color(0xFF5B3FE8)`, `press = FluidLiveDictationDefaults.pressColor(ink)`
       - dark: `ink = Color(0xFFFFFFFF)`, `accent = Color(0xFFC9BCFF)`, `press = FluidLiveDictationDefaults.pressColor(ink)`
   - Espone anche la funzione pura di calcolo del contrasto WCAG (o usata nel test) per certificare ≥ 4,5:1 su `under` e sul foglio 92 % sopra nero/bianco in chiaro e scuro.

2. **`SessionController.kt` (compatibilità costruttore al 100 %):**
   - Aggiungere parametro opzionale con default:
     `connectedApps: StateFlow<List<ConnectedApp>> = MutableStateFlow(emptyList())`
   - Esporre:
     - `val connectedApps: StateFlow<List<ConnectedApp>>`
     - `val lockedState: StateFlow<Boolean>` (aggiornato in `onShow(..., locked)` e quando `screen.setLockscreen(true)` cambia)
     - `val dictationActive: StateFlow<Boolean>` (vero quando l'ascolto corrente è in modalità dettatura nel campo)
     - `val temporaryChat: StateFlow<Boolean>` (default `false`; pronto per `noPersonalizedLearning = true` in chat temporanea)
     - `val voiceLinkError: MutableSharedFlow<FluidVoiceError>` o callback pulita per riportare errori STT/microfono a `FluidVoiceLink`
     - `val dictationCompleted: SharedFlow<Unit>` (o stato pulito) per notificare `FluidVoiceState.Done` alla tastiera al termine della trascrizione nel campo.
   - Metodi per la sessione vocale unica:
     - `startDictation(incognito: Boolean = false): DictationStartResult` (es. `Started`, `AlreadyListening`, `MicDenied`, `Busy`) — controlla `visible`, `microphoneGranted()`, `state` corrente (se già `Listening`, non apre un secondo microfono e ritorna `AlreadyListening`!), `runtime.isBusy`, poi lancia `runtime.startDictation(...)`.
     - `commitLiveDictation(): Boolean` (P5):
       - Legge `partial.value`; se `null` o blank restituisce `false`.
       - Chiama `voicePreparation.cancel()` e `runtime.cancelListening()` subito (annulla STT e qualunque trascrizione in corso senza aspettare Whisper né inviare ad Aria).
       - Aggiorna `draft.value = LiveDictationFormatter.append(draft.value, liveText)` e `textMode.value = true`.
       - Restituisce `true` (il chiamante invia `voiceLink.setState(FluidVoiceState.Done)` direttamente, anche da `Listening` o `Processing`!).
     - `cancelDictation()`: annulla preparazione e `runtime.cancelListening()`, non modifica `draft`, spegne `dictationActive`.
     - `mapVoiceError(kind: FailureKind): FluidVoiceError`:
       - `MICROPHONE` → `FluidVoiceError.Busy` (se permesso già concesso) o `MicDenied` (gestito prima del lancio)
       - `OFFLINE`, `NETWORK`, `TIMEOUT` → `FluidVoiceError.Network`
       - `NO_KEYS`, `UNAUTHORIZED`, `QUOTA`, `RATE_LIMIT`, `NO_PROVIDER`, `PROVIDER_UNAVAILABLE`, `OTHER`, `TRANSCRIPTION`, `INVALID_REQUEST` → `FluidVoiceError.Unavailable`
   - Verificare che `SessionController` non rompa nessuno dei test esistenti (`SessionAdmissionTest`, `SessionCloseTest`, `FreeOnlyEverywhereTest`, `MicrophonePermissionTest`, `MemoryFixUiTest`, `MemoryR2UiTest`).

3. **`AssistantComposer.kt` + `SessionBar.kt`:**
   - Aggiungere in `AssistantComposer` un parametro opzionale **`imeLink: FluidImeLink? = null`** (default `null`, così `ChatComposer.kt` resta 100 % invariato!).
   - Quando `imeLink != null`:
     - avvolgere il campo in `FluidImeLinkHost(imeLink)`
     - usare un `BasicTextField` con gli stessi stile, padding, `fluidNotificationFocusedField()`, placeholder e `KeyboardActions(onSend = { onSend() })` di `FluidComposerField`, passando **`keyboardOptions = imeLink.keyboardOptions(KeyboardOptions(imeAction = ImeAction.Send))`**!
   - Aggiungere parametro opzionale `dictationHalo: FluidComposerHalo? = null` (o disegnare il `FluidDictationGlow` / alone del campo sul bordo della capsula in `SessionBar`) rispettando `reducedMotion` e senza far sbordare la luce nella fascia della barra della tastiera!
   - In `SessionBar`:
     - usare `inlineField = true` (il campo `.6c` compatto con capsula vetro, pulsante allega schermo `leading`, campo testo con `imeLink`, disco primario Invio 34 dp / microfono / stop / zitta a destra);
     - mantenere `placeholder = "Scrivi ad Aria…"` (o `"Chiedi ad Aria"`, in linea con `AriaChatStrings` / `P-80`);
     - quando la tastiera è aperta o `draft` non è vuoto e l'utente tocca il microfono del campo, usare `onDictate` (o `onVoice` quando il campo è vuoto e la tastiera chiusa, così la voce invocata a tastiera chiusa continua a mandare direttamente la domanda ad Aria!);
     - **NON** sostituire il campo con `FluidComposerVoiceLine` mentre la dettatura usa `FluidLiveDictationText` (l'utente vede il campo fermo col suo alone e le parole grandi nel canvas o sopra il campo!).

### Tappa 3 · Finestra, P-78, K-14, Perla e Suggerimenti (`PampaiSession.kt`, `SessionOverlay.kt`, `SessionSuggestions.kt`, `SessionNotice.kt`, `SessionCard.kt`)

1. **`PampaiSession.kt` + `SessionEntryPoint.kt`:**
   - In `SessionEntryPoint.kt`: aggiungere `fun remoteCatalogs(): RemoteCatalogs` (`RemoteCatalogs` è già nella whitelist `withoutDatabase` di `DataStartupWiringTest`!).
   - In `PampaiSession.prepare()`: passare `connectedApps = entry.remoteCatalogs().state` a `SessionController`.
   - In `PampaiSession.onCreateContentView()`:
     - Cambiare `SOFT_INPUT_ADJUST_RESIZE` → **`WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING`** (finestra a tutta altezza sotto l'IME, pop-up che non si ridimensiona!).
     - Garantire esplicitamente che né `host` né `composeView` né la finestra impostino `filterTouchesWhenObscured = true` (lasciarlo `false`, documentato con riferimento `P-80` / K-14).
   - Mantenere intatti `onPrepareShow`, `onShow`, `onHandleAssist`, `onHandleScreenshot`, `onLockscreenShown`, `onHide`, `onDestroy`, `onBackPressed`, `onComputeInsets`, `expandToApp`, `openApp`, `onChip`.

2. **`SessionOverlay.kt` (architettura a strati):**
   - Stato del collegamento IME in composizione:
     - `darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f` (o `GlassDefaults.isDarkSurface()`)
     - `locked by controller.lockedState.collectAsStateWithLifecycle()`
     - `temporary by controller.temporaryChat.collectAsStateWithLifecycle()`
     - `var rawCanvas by remember { mutableStateOf(FluidVoiceCanvas.Unavailable) }`
     - `voiceLink = rememberFluidVoiceLink(listener)` collegato a `SessionController` (`onListen`, `onStop`, `onCancel`, `onCanvasChanged { rawCanvas = it }`)
     - `imeLink = rememberFluidImeLink(look = AriaKeyboardLook.lookFor(darkTheme, locked), voice = voiceLink, noPersonalizedLearning = temporary)`
     - Effetti `LaunchedEffect` che sincronizzano `state` / errori / completamento dettatura → `voiceLink.setState(...)` e `controller.micLevel` (durante `Listening`) → `voiceLink.sendLevel(it.level)`.
   - Calcolo coordinate reali della zona `FluidVoiceCanvas` (K-14 / P2 / P3 / P7):
     - Leggere `imeBottomPx = WindowInsets.ime.getBottom(density)` (animato) e i confini reali della finestra su schermo (`windowLeftPx`, `windowTopPx`, `windowRightPx`, `windowBottomPx`, `screenWidthPx`, `screenHeightPx`, con parametro opzionale iniettabile o lettura da `LocalView.current` / `LocalConfiguration` + `onGloballyPositioned` così è sia esatto sul dispositivo vero sia testabile in Robolectric!).
     - Calcolare `canvasZone = if (voiceLink.incognito || locked) null else rawCanvas.zoneInWindow(winLeft, winTop, winRight, winBottom, screenW, screenH, imeBottomPx)`.
   - Strati dal fondo verso l'alto:
     1. **Sfondo + screenshot + scrim + marquee di ritaglio** (invariato come `.glassBackdropSource(backdrop)` per il vetro, tap fuori chiude, drag ritaglia).
     2. **Fondo continuo del foglio sotto l'IME (Samsung 92 %):** quando `imeBottomPx > 0` e `!selecting`, un rettangolo ancorato in basso alto `imeBottomPx` con `AriaKeyboardLook.sheetBackingColor(darkTheme, opaque = dense)` (`under[0]` al 92 %, o 100 % con Riduci trasparenza / contrasto alto) così sotto la tastiera trasparente c'è sempre il colore dichiarato in `under` anche sui Samsung senza blur fra finestre.
     3. **Fascio di luce di Aria (`FluidDictationGlow`, P-78):**
        - **Caso A · tastiera trasparente con canvas (`canvasZone != null && !voiceLink.incognito`):**
          - Attivo quando `listening || transcribing`; `processing = transcribing`; `ceiling = with(density) { canvasZone.topPx.toDp() }` (**P7**: spento nella barra della tastiera, sfuma nei 64 dp sotto!).
          - Disegnato a tutta altezza (`Modifier.fillMaxSize()`, `edge = FluidDictationGlowEdge.Bottom`, `layer = FluidDictationGlowLayer.Under`, `reducedMotion = reducedMotion`).
        - **Caso B · tastiera visibile ma coprente/incognito/v1.0/non-Pampa (`imeBottomPx > 0 && canvasZone == null`):**
          - **P4:** **NESSUN** `FluidDictationGlow` sotto la tastiera (lo disegna la tastiera col `level` ricevuto da `voiceLink`!).
        - **Caso C · tastiera chiusa (`imeBottomPx == 0`):**
          - Attivo durante `listening || transcribing || processingAria` (dove `processingAria` copre `Classifying`, `Working`, `WaitingRateLimit`, `SwitchingProvider`), con `processing = transcribing || processingAria`, `ceiling = Dp.Unspecified`, ancorato al fondo del foglio del pop-up (o finestra).
     4. **Parole dal vivo nella zona dei tasti (`FluidLiveDictationText`, K-14, solo Caso A):**
        - Quando `canvasZone != null && !voiceLink.incognito && (listening || transcribing)`:
          - Posizionato esattamente in `offset { IntOffset(0, canvasZone.topPx) }` con `fillMaxWidth().height(with(density) { canvasZone.heightPx.toDp() })` (sopra il fascio, sotto la barra della tastiera).
          - `text = partial.orEmpty()`, `haloColor = AriaKeyboardLook.sheetColor(darkTheme)`, `colors = AriaKeyboardLook.liveDictationColors(darkTheme)`, `enabled = !partial.isNullOrBlank()`, `reducedMotion = reducedMotion`, `onCommit = { if (controller.commitLiveDictation()) voiceLink.setState(FluidVoiceState.Done) }`.
     5. **Il foglio del pop-up** (ancorato sopra `imeBottomPx` + `navigationBarsPadding()` quando `imeBottomPx == 0`; quando `imeBottomPx > 0` gli angoli inferiori diventano `0.dp` per fondersi senza cucitura `seam:none` col prolungamento sotto la tastiera!):
        - Fondo: vetro `glassSurface` + tinta di supporto Samsung 92 % (`AriaKeyboardLook.sheetBackingColor(darkTheme, dense)`) per garantire leggibilità e coerenza con `under[0]`.
        - **Intestazione:**
          - **`FluidAriaMark`** (`size = FluidAriaMarkDefaults.Small`, `state = state.ariaState()`, `level = { controller.micLevel.value.level }`, `animated = true`, `announce = exchange == null` — **unica Perla animata nella finestra!**)
          - Titolo `"Aria"`
          - `SessionModelControl(controller, conversationId)` (PA-06 intatto)
          - Azione `"Apri"` / `"Continua nell'app"` (bersaglio ≥ 48 dp, con `contentDescription = "Continua nell'app"` e `maxLines = 1` + `TextOverflow.Ellipsis` per resistere al 200 % font scale)
          - Pulsante chiudi `FluidGlassRoundButton` (`48.dp`, `"Chiudi Aria"`).
        - **Corpo della risposta (`SessionCard`):** invariato nella logica `currentExchange`, con `AriaMarkdown` unico; `AnimatedVisibility` dei chip protetta da `reducedMotion`.
        - **Avviso (`SessionNotice`):** token `FluidMotion` al posto di `fadeIn() + expandVertically()` / `fadeOut() + shrinkVertically()` nudi.
        - **Area dinamica sopra il campo:**
          - Se `(listening || transcribing) && (canvasZone == null || voiceLink.incognito)` e `!partial.isNullOrBlank()`: mostra **`FluidLiveDictationText`** qui (ripiego `P4` / tastiera chiusa), col tocco che chiama `commitLiveDictation()` (e `voiceLink.setState(FluidVoiceState.Done)` se collegato).
          - Altrimenti, se `!locked && exchange == null && !state.isBusy && draft.isBlank() && attachments.isEmpty() && suggestions.isNotEmpty()`: mostra **`SessionSuggestionsRow`** (bolle contestuali con icona app, un tocco chiama `controller.ask(prompt)` subito).
        - **Chip allegati (`AttachmentChips`):** se `attachments.isNotEmpty()`.
        - **Campo (`SessionBar`):** stile `.6c` con `imeLink`, `FluidImeLinkHost`, e alone P-78 contenuto entro il perimetro della capsula (mai nella fascia della barra della tastiera!).

3. **`SessionSuggestions.kt` (nuovo file puro + composable):**
   - `data class SessionSuggestion(val id: String, val label: String, val prompt: String, val packageName: String?, val fallbackIcon: ImageVector)`
   - `object SessionSuggestions { fun build(screen: ScreenContextStore.Snapshot, connected: List<ConnectedApp>, locked: Boolean, maxCount: Int = 4): List<SessionSuggestion> }`
   - Regole di priorità:
     - Se `locked == true` → **`emptyList()`** (zero fuga di dati o app collegate su blocco schermo!).
     - 1°: contesto dello schermo (se `screen.screenshot != null` o `screen.windows.any { it.lines.isNotEmpty() }`):
       - Se `screen.foregroundPackage` corrisponde a un'app collegata pronta → bolla contestuale dedicata a quell'app (con la sua icona) + `"Riassumi schermo"` se c'è spazio;
       - altrimenti `"Riassumi schermo"` (`"Riassumi quello che c'è sullo schermo"`, icona di `foregroundPackage` se noto, altrimenti `Icons.Rounded.AutoAwesome` / `Icons.Rounded.Description`).
     - 2°: app Pampa collegate con `availability == RemoteAvailability.INSTALLED_OK` (ordinate stabilmente, deduplicate per `domain`):
       - mappatura pulita per domini noti (`weather`/`meteo`, `school`/`classeviva`, `transit`/`bus`/`trasporti`, `notes`/`quaderno`, `mail`, `music`/`fluidify`, `archive`, `store`) + fallback generico `"Chiedi a ${app.label}"` per qualsiasi altra app collegata; ogni bolla porta il `packageName` dell'app per mostrarne l'icona vera.
     - 3°: se restano meno di 3 bolle (nessuna app collegata e nessuno schermo catturato), completare con al più 2 suggerimenti utili di sistema (`"Metti un timer"`, `"Che tempo fa?"`) fino a max 3.
   - Composable `SessionSuggestionsRow`: `Row` con `horizontalScroll(rememberScrollState())`, `Arrangement.spacedBy(8.dp)`, bolle con icona app caricata in modo sicuro via `PackageManager.getApplicationIcon` (con `runCatching` → `fallbackIcon`), altezza bersaglio ≥ 48 dp, leggibile al 200 % di font scale, `Role.Button`.

4. **`SessionNotice.kt` e `SessionCard.kt`:**
   - `SessionNotice.kt:67-68`: sostituire `fadeIn() + expandVertically()` / `fadeOut() + shrinkVertically()` nudi con:
     ```kotlin
     enter = if (reducedMotion) EnterTransition.None else fadeIn(FluidMotion.fadeIn()) + expandVertically(FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy)),
     exit = if (reducedMotion) ExitTransition.None else fadeOut(FluidMotion.fadeOut()) + shrinkVertically(FluidMotion.intSize(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy)),
     ```
   - `SessionCard.kt:284-285`: rispettare `LocalFluidMotionPolicy.current.reducedMotion` anche su `AnimatedVisibility` dei chip (`EnterTransition.None` / `ExitTransition.None` quando ridotto).

---

## 3. Piano di verifica obbligatorio

Tutti i nomi dei nuovi `@Test` devono essere **`< 50` caratteri** (evita `FileSystemException` su Windows!).

### Nuove suite di test richieste
1. **`AriaKeyboardLookTest.kt`** (`:feature-assistant`):
   - Token chiaro esatto di 365 caratteri identico byte-per-byte a `P-80-modo-aria.md`; token scuro con `mode:dark`.
   - Verifica contrasto WCAG ≥ 4,5:1 di `ink` (`#141925` chiaro / `#FFFFFF` scuro) sopra tutti e 4 i colori `under` E sopra il foglio al 92 % composto su nero puro e bianco puro, in chiaro e in scuro.
   - Blocco schermo → `look == null` ma `dev.pampa.voice=1` presente; chat temporanea → `IME_FLAG_NO_PERSONALIZED_LEARNING`.
2. **`LiveDictationFormatterTest.kt`** (`:core-assistant` o `:feature-assistant`):
   - Bozza vuota → maiuscola iniziale, nessuna punteggiatura aggiunta.
   - Bozza non vuota → spazio singolo, maiuscola solo dopo `.`/`!`/`?`/`\n`, nessuna punteggiatura aggiunta.
   - Testo grezzo vuoto/spazi → bozza invariata.
3. **`SessionSuggestionsTest.kt`** (`:feature-assistant`):
   - Schermo + app collegate pronte → bolle contestuali con `packageName`, max 4, escluse app `NOT_READY`/`NO_PERMISSION`.
   - Blocco schermo (`locked = true`) → lista vuota (zero fughe).
   - Tocco su bolla nella UI chiama subito `ask(prompt)`.
4. **`SessionImeLinkTest.kt`** (`:feature-assistant`, Robolectric + Compose):
   - `EditorInfo` emesso dal campo reale di `SessionBar` / `PampaiSessionOverlay` contiene `dev.pampa.keyboard.look=1;...` + `dev.pampa.voice=1`.
   - Comando `Listen` da tastiera Pampa affidabile → avvia dettatura unica, invia `state=listening` e `level`, `Stop` trascrive nel campo (`draft`) senza inviare al modello e invia `state=done`.
   - `Listen` mentre già in ascolto → riusa la stessa sessione senza un secondo microfono.
   - Tocco su `FluidLiveDictationText` in `Listening` e in `Transcribing` (`P5`) → inserisce testo grezzo formattato in `draft`, annulla STT/trascrizione, invia `state=done` direttamente.
   - `Cancel` → annulla STT, non tocca `draft`, invia `state=idle`.
   - `canvas: true` (finestra coprente) → parole nella zona tastiera e `ceiling` passato; `canvas: false` o `incognito` → parole nel pop-up sopra il campo e nessun fascio sotto la tastiera (`P4`).
   - `SessionComposeHost` e il suo `ComposeView` hanno `filterTouchesWhenObscured == false`.
5. **`SessionUiRefactorTest.kt`** (`:feature-assistant`, Robolectric + Compose):
   - Esattamente 1 `FluidAriaMark` montata, mappata su tutti e 7 gli stati `FluidAriaState`.
   - Tema scuro, scala carattere 200 %, RTL, `reducedMotion = true`, semantica TalkBack (Perla, suggerimenti, `FluidLiveDictationText`, `SessionNotice`), `SessionModelControl` con PA-06 `freeOnly`.
6. **`SessionDictationRuntimeTest.kt`** (`:core-assistant`):
   - `AssistantRuntime.startDictation`: singolo microfono condiviso, `incognito = true` azzera `hint`, risultato va a `onResult` senza inviare al modello, `cancelListening` annulla pulitamente.

### Invarianti e gate di uscita sulla Cloud VM
- Suite completa fresca con `--rerun` (svuotando prima le 3 cartelle XML):
  - `:core-assistant:testDebugUnitTest --rerun`
  - `:feature-assistant:testDebugUnitTest --rerun`
  - `:app:testDebugUnitTest --rerun`
- Build e verifiche statiche:
  - `:app:assembleDebug :app:assembleProva :app:lintDebug :app:lintVitalProva :app:verificaMetodiDexDebug :app:verificaMetodiDexProva`
- Controlli meccanici:
  - `git diff --check origin/main..HEAD` pulito (exit 0)
  - `engine/` fermo a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` e pulito
  - `core-assistant/schemas`, `docs/piano-4.0/piano.md`, `docs/piano-4.0/STATO.md`, `AndroidManifest.xml` (nessun permesso nuovo) intatti
  - Zero import Compose / `engine-ui` / `engine-ime-link` in `:core-assistant`
  - Scrivere il resoconto in `docs/piano-4.0/F8a-report.md` e fare `git push origin f12/8a-popup`.
