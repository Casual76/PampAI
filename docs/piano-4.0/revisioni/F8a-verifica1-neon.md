# Verifica indipendente Giro 1 · `F12.pampai.8a — Il pop-up di Aria, rifatto`

- **Revisore:** verifica indipendente (Giro 1, sola lettura su codice, test e configurazione)
- **Modalità:** **Gradle NV · dispositivo NV** (nessun build, nessun test eseguito, nessun emulatore/dispositivo/adb)
- **Worktree:** `D:\t3-worktrees\pampai\f12-8a` (ramo `f12/8a-popup`)
- **Base (`origin/main`):** `784ca511152c5446e3189f9457e12c3e54d5ceb8`
- **HEAD verificato:** `08a198725ae9e5801150dec9f9eebb87db2ff583`
- **Engine verificato:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`v4.0.0-r38`, pulito)

## Verdetto

**`DA CORREGGERE`**

L'impianto generale è pulito: tutti i controlli meccanici sono verdi, `engine/` è intatto, `ChatComposer.kt` non ha subito alcuna modifica, il gettone P-80 variante B combacia byte per byte con `P-80-modo-aria.md` (365 caratteri, contrasto WCAG ≥ 4,5:1 verificato indipendentemente su tutte le 12 coppie), `SessionNotice`/`SessionCard` usano correttamente `FluidMotion` e `reducedMotion`, e la finestra usa `SOFT_INPUT_ADJUST_NOTHING` (API ≥ 30) con `filterTouchesWhenObscured = false`.

Tuttavia l'audit sul codice reale ha individuato **4 rilievi `BLOCCANTI`** (blocco permanente della tastiera in `processing` su Stop del campo, timeout 1 s su `Listen` in `Transcribing`, mancato invio sincrono di `idle` su `onHide()`, fascio `FluidDictationGlow` a tastiera chiusa coperto dal foglio opaco 92–100 %) e **6 rilievi `DA CORREGGERE`** (incoerenza voce→domanda su `Listen`/`Stop` dalla tastiera, race condition in `AssistantRuntime.startDictation`/`SessionController`, salto della tastiera in chiusura su `isImeVisible`, coordinate `SessionWindowGeometry` su `rootView` invece del contenitore Compose, icona stantia in `SuggestionIcon`, pulizia incompleta su `onLockscreenShown()` tardiva) da sistemare prima del merge.

---

## 1. BLOCCANTI

### B-1 · Stop nella `SessionBar` durante `Transcribing` lascia `dictationActive = true` e blocca la tastiera in `processing` senza scadenza
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionBar.kt:104`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:467` (e `380-384`)
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionVoiceBridge.kt:80-85`
- **Causa concreta:** Durante la trascrizione di una dettatura (`dictationFlow.value == true`, `voiceLink.state == FluidVoiceState.Processing`), toccare il pulsante Stop nel campo (`SessionBar.kt:104`: `onStopListening = { if (transcribing) onStop() else onStopVoice() }`) invoca `controller.cancel()` (`SessionController.kt:467`). `cancel()` chiama `runtime.cancel()`, che pubblica `AssistantState.Cancelled` e cancella `voiceJob` con `CancellationException` (quindi `onResult`, `onNoSpeech` e `onFailure` non girano), ma **non reimposta `dictationFlow.value = false`**. Quando `SessionVoiceBridge.sync(Cancelled, dictationActive = true)` viene invocato (`SessionVoiceBridge.kt:80-85`), `consumeOutcome()` restituisce `false` e la guardia `!dictationActive` è `false`: `link.setState(FluidVoiceState.Idle)` non viene mai chiamato. Poiché da contratto `processing` non scade mai (`FluidVoiceLinkContract.kt:93`), la tastiera rimane intrappolata in `processing` (senza tasti) finché l'utente non tocca la ✕, e `dictationActive` resta sporco a `true`. Lo stesso mancato reset vale per `SessionController.voiceToText()` (riga 380) e per cancellazioni esterne di `voiceJob` (es. `runtime.cancel()` / `runtime.startListening()` dall'app).
- **Correzione richiesta:** Azzerrare sempre `dictationFlow.value = false` in `SessionController.cancel()` e `voiceToText()`, e garantire che anche un'uscita per `CancellationException` di `AssistantRuntime.startDictation` pulisca `dictationFlow` (es. callback `onCancelled` o `finally` protetto da token). Aggiungere un test di regressione che prema lo Stop della `SessionBar` durante `Transcribing`.

### B-2 · Comando `Listen` dalla tastiera durante `AssistantState.Transcribing` non invia alcuno `State` → timeout 1 s «L'app non risponde»
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:402-403`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionVoiceBridge.kt:66, 79`
  - `engine/engine-ime-link/src/main/kotlin/dev/antigravity/fluidengine/imelink/FluidVoiceLink.kt:191-195`
- **Causa concreta:** Se la tastiera invia `FluidVoiceCommand.Listen` mentre `controller.liveState() == AssistantState.Transcribing` (es. nuova connessione IME o seconda pressione del microfono mentre Whisper sta trascrivendo), `SessionController.startDictation` restituisce `DictationStartResult.AlreadyListening` (`SessionController.kt:403`). `SessionVoiceBridge.reply` invoca `sync(Transcribing, ...)` (`SessionVoiceBridge.kt:66`), che a riga 79 esegue `if (link.state == FluidVoiceState.Listening) link.setState(FluidVoiceState.Processing)`. Quando `link.state` è `Idle`, `Done`, `Error` oppure già `Processing`, `setState` non viene chiamato (`stateChanges == before`), e neppure il fallback di `FluidVoiceLink.kt:195` (`if (stateChanges == before && state == FluidVoiceState.Listening) sendState()`) scatta. Alla tastiera non arriva nessun `dev.pampa.voice.state`, causando lo scadere di `ListenReplyTimeoutMillis` (1 s, `FluidVoiceLinkContract.kt:86`: «L'app non risponde»).
- **Correzione richiesta:** Durante `Transcribing` il microfono è già chiuso: in `SessionController.startDictation` restituire `DictationStartResult.Busy` (risposta immediata `Error(Busy)`), oppure — se si intende continuare a mostrare la trascrizione in corso — chiamare esplicitamente `link.setState(FluidVoiceState.Processing)` su `AlreadyListening` quando `liveState() == Transcribing`.

### B-3 · A tastiera chiusa (`GlowPlace.Sheet`, Caso C) `FluidDictationGlow` è disegnato dietro il foglio opaco al 92 %–100 %
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionOverlay.kt:337-357` (Strato 3: `FluidDictationGlow`, `fillMaxSize()`, `edge = Bottom`)
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionOverlay.kt:360-388` (Strato 4: `Column` del foglio ancorata in basso con `.glassSurface(...)` e `.background(AriaKeyboardLook.sheetBackingColor(darkTheme, opaque = dense), sheetShape)`)
- **Causa concreta:** In Caso A (tastiera aperta con `canvas`), `ImeBacking` (Strato 2) sta sotto `FluidDictationGlow` (Strato 3) e il foglio (Strato 4) sale sopra `imeBottom`, lasciando il fascio scoperto nella zona trasparente dei tasti. In Caso C (tastiera chiusa, `imeVisible == false`, `plan.glow == GlowPlace.Sheet`), invece, il foglio (Strato 4) poggia sul bordo inferiore dello schermo **sopra** lo Strato 3 con un riempimento `under[0]` al **92 %** (e **100 % opaco** con «Riduci trasparenza» o contrasto alto) sopra `glassSurface`. La luce che sale dal basso in ascolto e il fascio orizzontale durante l'elaborazione (`Classifying`/`Working`/`WaitingRateLimit`/`SwitchingProvider`, quando per giunta la `SessionCard` è visibile e alta fino all'85 % dello schermo) risultano coperti al 92–100 % proprio nella zona d'origine.
- **Correzione richiesta:** Per `GlowPlace.Sheet` (tastiera chiusa), disegnare `FluidDictationGlow` **sopra** lo sfondo del foglio e **sotto** i contenuti del foglio (`FluidDictationGlow(layer = FluidDictationGlowLayer.Under, ...)` all'interno del contenitore del foglio, con `cornerRadius` allineato a `FluidRadius.Sheet` e clippato alla sagoma del foglio), lasciando lo Strato 3 full-screen con `ceiling` al solo `GlowPlace.Keyboard`.

### B-4 · `onHide()` durante `Listening` / `Processing` non invia `FluidVoiceState.Idle` alla tastiera prima di `host.pause()` e dello stacco dell'IME
- **Dove:**
  - `app/src/main/kotlin/dev/pampa/pampai/assist/PampaiSession.kt:260-271`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:296-309`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionOverlay.kt:229-236`
  - `engine/engine-ime-link/src/main/kotlin/dev/antigravity/fluidengine/imelink/FluidVoiceLink.kt:243-253, 270`
- **Causa concreta:** Quando l'utente chiude il pop-up (tap fuori dal foglio, «Chiudi Aria», tasto Indietro o «Apri» nell'app) mentre è in corso `Listening` o `Processing`, `PampaiSession.onHide()` chiama `controller.onHide()` e **subito dopo, sincronamente**, `host.pause()` (riga 269) e `super.onHide()` (riga 270). `SessionOverlay` propaga `Idle` a `voiceLink` solo in modo asincrono dentro `LaunchedEffect` (`combine(controller.state, controller.dictationActive)` a riga 231) e non ha alcun `DisposableEffect` né notifica sincrona. Prima che il collettore possa girare, la pausa/chiusura della finestra provoca `FluidImeLink.detachCompose` → `voiceLink.unbindField(view)` (`view = null; enabled = false`), dopo cui qualsiasi `voiceLink.setState(Idle)` diventa un no-op silenzioso. La tastiera non viene mai avvisata con `state = idle`.
- **Correzione richiesta:** Notificare sincronamente `voiceLink.setState(FluidVoiceState.Idle)` (se in `Listening` o `Processing`) al momento di `onHide()` / `onCancel` / `DisposableEffect` (es. agganciando un listener sincrono di chiusura sul `SessionController` o chiamando un `bridge.onSessionClosing()` prima di `actions.hide()`/`actions.expand()` e in `onDispose`), verificandolo con una prova dedicata.

---

## 2. DA CORREGGERE

### C-1 · Incoerenza di contratto se la tastiera manda `Listen` + `Stop` mentre il pop-up sta già ascoltando in modalità voce → domanda (`startVoice`)
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:352-375, 402-403`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionVoiceBridge.kt:35-42, 66, 80-85`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantRuntime.kt:499-555`
- **Causa concreta:** Se Aria ha già aperto il microfono tramite `controller.startVoice()` (`runtime.startListening(...)`, `dictationFlow == false`) e la tastiera manda `Listen`, `startDictation` torna `AlreadyListening` senza cambiare destinazione né applicare `link.incognito`. Da lì si producono quattro incoerenze:
  1. Quando l'utente tocca «Fine» sulla tastiera (`Stop`, TalkBack «Fine: Aria sistema il testo»), `startListening` esegue `enqueue(...)` e **manda la domanda direttamente al modello** anziché scrivere in `draft`, mentre `SessionVoiceBridge.sync(Working, false)` manda `Idle` anziché `Done`.
  2. Se la tastiera ha dichiarato `incognito = true`, l'ascolto già aperto ha usato `hint` non nullo e `temporary = false`, salvando poi la domanda in cronologia.
  3. Su silenzio (`InitialSilence`/`HeardNothing`) o errore STT di quella sessione, `dictationOutcome` non viene aggiornato e la tastiera riceve `Idle` anziché `Error(NoSpeech/Network/…)`.
  4. Al contrario, toccare le parole dal vivo (P5) nella stessa sessione chiama `commitLiveDictation()` → scrive in `draft` e manda `Done`.
- **Correzione richiesta:** Quando `Listen` arriva dalla tastiera mentre è attivo un ascolto `startListening` del pop-up, decidere esplicitamente una semantica coerente (idealmente promuovere l'ascolto in corso a dettatura nel campo — rispettando `Done`/`Error`, e riavviando senza `hint` se `incognito == true`), e coprire con test la sequenza completa `startVoice` → `Listen` → `Stop`/`Cancel`/errore/P5.

### C-2 · Race condition in `AssistantRuntime.startDictation` e `SessionController` (ordine `publish(Idle)` vs `onNoSpeech`/`onFailure`, `onResult` vs `commitLiveDictation`/`cancelDictation`, doppio tocco P5, `voiceJob` fuori da `lock`)
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantRuntime.kt:582-595, 612-630`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:71, 210, 405-456`
- **Causa concreta:**
  1. **`publish(Idle)` prima di `onNoSpeech()`/`onFailure()` (`AssistantRuntime.kt:617-629`):** a differenza di `onResult` (chiamato prima di `publish(Idle)` alle righe 614-615) e di quanto dichiarato in `SessionController.kt:178-180` e `F8a-report.md` § 2.2, `onNoSpeech()` e `onFailure()` vengono eseguiti **dopo** `publish(token, AssistantState.Idle)`. Tra la pubblicazione di `Idle` su `Dispatchers.Default` e il callback, `runtime.state` è già `Idle`: una seconda `startDictation()` (o `onHide()`) può partire subito e venire poi invalidata dal vecchio `finishDictation(error)`, spegnendo `dictationFlow` e mandando `Error` sopra la nuova sessione `Listening`.
  2. **Corsa `onResult` su `Dispatchers.Default` vs `commitLiveDictation()` / `cancelDictation()` su Main (`SessionController.kt:71, 210, 412-456`):** `visible` e `draftGeneration` non sono `@Volatile` e vengono letti su `Dispatchers.Default` durante `onResult`, dove anche `draft.value = append(draft.value, text)` è un read-modify-write non sincronizzato. Inoltre né `commitLiveDictation()` né `cancelDictation()` incrementano `draftGeneration`: se `voiceJob` supera `isCurrent(token)` un attimo prima di un tocco P5 o di `Cancel`, `onResult` passa comunque il controllo `visible && generation == draftGeneration`, **duplicando** il testo nella bozza (o inserendo testo dopo `Cancel`) e generando un `Done` spurio.
  3. **Doppio tocco rapido su `commitLiveDictation()` (`SessionController.kt:437-446`):** `commitLiveDictation()` legge `partial.value` senza verificare che `liveState()` sia `Listening` o `Transcribing`. Poiché nel vero `AssistantRuntime.cancelListening()` il reset di `stt.state` (e quindi di `partial`) avviene in modo asincrono su `Dispatchers.Default`, un secondo tocco prima della propagazione di `partial = null` accoda il testo una seconda volta in `draft`.
  4. **`voiceJob` fuori da `synchronized(lock)` (`AssistantRuntime.kt:582-595`):** leggere `previous = voiceJob` e scrivere `voiceJob = scope.launch` fuori dal lock permette a `cancelListening()` tra riga 592 e riga 594 di mancare il nuovo `voiceJob`.
- **Correzione richiesta:** Chiamare `onNoSpeech()`/`onFailure()` **prima** di `publish(token, Idle)` (protetti da `isCurrent(token)`), creare `voiceJob` con `CoroutineStart.LAZY` sotto `lock` (poi `start()`), proteggere/serializzare gli aggiornamenti di dettatura in `SessionController` con un token di dettatura incrementato anche da `commitLiveDictation()`/`cancelDictation()` e verificare `liveState() is Listening || Transcribing` in apertura di `commitLiveDictation()`.

### C-3 · Regressione animazione di chiusura tastiera: `imePadding()` e `ImeBacking` rimossi di colpo su `WindowInsets.isImeVisible`
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionOverlay.kt:242, 326-334, 360-364`
- **Causa concreta:** Su Android 11+, `WindowInsets.isImeVisible` riflette la visibilità bersaglio e passa a `false` **all'inizio** dell'animazione di discesa della tastiera, mentre `WindowInsets.ime` è ancora in corsa da `imeBottom` verso `0`. Poiché `ImeBacking` (riga 326) e `Modifier.imePadding()` (riga 362) sono applicati solo dentro il ramo `imeVisible`, al primo fotogramma della chiusura: (a) il fondo al 92 % sotto la tastiera trasparente sparisce di colpo mostrando lo scrim/screenshot; (b) il foglio perde `imePadding()` di colpo e salta in fondo allo schermo dietro la tastiera che sta ancora scendendo (nel baseline `SessionOverlay.kt:177`, `.imePadding()` era sempre presente).
- **Correzione richiesta:** Mantenere `windowInsetsBottomHeight(WindowInsets.ime)` su `ImeBacking` e `imePadding()` sul foglio (combinato con `navigationBars` via `WindowInsets.ime.union(WindowInsets.navigationBars)`) in modo che entrambi accompagnino fluidamente l'animazione fino a `0 px`, senza toglierli su `isImeVisible == false`.

### C-4 · `SessionWindowGeometry.of(view)` misura `view.rootView` invece del contenitore Compose di `ceiling` e `offset`
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionOverlay.kt:136-142, 247-249, 266, 339, 434`
- **Causa concreta:** `SessionWindowGeometry.of(view)` ricava `left/top/right/bottom` da `view.rootView` (`DecorView`), per cui `rawCanvas.zoneInWindow(...)` calcola `canvasZone.topPx` rispetto al bordo superiore di `DecorView`. Sia `FluidDictationGlow(ceiling = canvasZone.topPx.toDp())` sia `FluidLiveDictationText(Modifier.offset { IntOffset(0, canvasZone.topPx) })`, però, vivono nelle coordinate locali del `Box` esterno (`AndroidComposeView` / `SessionComposeHost`). Se la `contentFrame` della `VoiceInteractionSession` (o un host/cutout OEM) ha un offset verticale rispetto a `DecorView`, sia il tetto della luce P7 sia le parole dal vivo vengono traslati di quell'offset (rischiando luce nella barra tastiera o testo tagliato in basso).
- **Correzione richiesta:** Leggere origine e dimensioni sullo schermo direttamente dalle `LayoutCoordinates` del `Box` esterno dentro `onGloballyPositioned` (`positionOnScreen()` + `size`), oppure da `view.getLocationOnScreen` + `view.width`/`view.height` anziché `view.rootView`.

### C-5 · `SuggestionIcon` mantiene l'icona dell'app precedente quando una bolla ricomposta passa a `packageName == null`
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionSuggestions.kt:183, 215-229`
- **Causa concreta:** `SessionSuggestionsRow` (riga 183) costruisce le bolle con `suggestions.forEach` senza `key(suggestion.id)`. In `SuggestionIcon` (righe 217-222), `produceState<ImageBitmap?>(initialValue = null, suggestion.packageName)` conserva il `MutableState` fra cambi di chiave: quando nella stessa posizione una bolla con `packageName != null` viene sostituita da una bolla di sistema (`packageName == null`, es. «Metti un timer»), l'effetto fa `val name = suggestion.packageName ?: return@produceState` **senza azzerare `value = null`**, lasciando l'icona della vecchia app sulla bolla di sistema (e durante il caricamento IO su un nuovo pacchetto mostra temporaneamente l'icona del pacchetto precedente).
- **Correzione richiesta:** Avvolgere `SuggestionBubble` in `key(suggestion.id)` e impostare `value = null` all'inizio del blocco `produceState` prima del `return@produceState`.

### C-6 · `onLockscreenShown()` tardiva non pulisce conversazione, bozza, allegati o turno ereditati da una sessione sbloccata
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:221-228`
- **Causa concreta:** Se `PampaiSession.onLockscreenShown()` arriva mentre `visible == true` (es. telefono bloccato a overlay aperto, o race iniziale con `KeyguardManager`), `SessionController` imposta `locked = true` e `lockedFlow.value = true` (spegnendo aspetto tastiera, canvas e suggerimenti), ma non esegue l'isolamento che `onShow(locked = true)` applica alle righe 249-255 (`runtime.cancel()`, `runtime.selectSessionConversation(null)`, svuotamento di `draft` e `attachmentsFlow`, `dictationFlow.value = false`). Una conversazione sbloccata continuata entro i 2 minuti resterebbe esposta sul blocco schermo.
- **Correzione richiesta:** Alla transizione `!locked` → `snapshot.lockscreen && visible`, eseguire la stessa pulizia completa di `onShow(locked = true)`.

---

## 3. NOTE

### N-1 · Qualità e lacune nei 52 nuovi test
- **`LiveDictationFormatterTest.kt:14, 27`:** i test applicano `.trim()` (riga 14) e `.replace("  ", " ")` (riga 27) sul risultato del SUT, mascherando che `append("   ", "  ciao come stai  ")` restituisce `"   Ciao come stai"` (3 spazi in testa) e `append("Davvero?  ", "sì")` restituisce `"Davvero?  Sì"`. Conviene decidere se una bozza tutta spazi vada ripulita prima di appendere o testare l'output esatto senza post-elaborazioni nel test.
- **`SessionUiRefactorTest.kt:135`:** `assertEquals(AriaPearlSpec(..., announce = shown.single().announce), shown.single())` confronta `announce` con sé stesso (parzialmente tautologico); manca inoltre una prova che `announce == false` quando `exchange != null`.
- **`AriaKeyboardLookTest.kt:44`:** `if (doc != null)` salta silenziosamente il confronto con `P-80-modo-aria.md` se il file non viene trovato nella working directory; meglio fallire esplicitamente (`assertNotNull(doc)`).
- **`SessionOverlayRig.kt` e copertura `SessionImeLinkTest`:** il rig azzera `partial` in modo sincrono in `cancelListening()` (riga 126) e chiama `onNoSpeech()` prima di `Idle` (righe 145-148, opposto al vero `AssistantRuntime.kt:617-620`), e `noSpeech()`/`onFailure()` non sono chiamati da alcun test. Mancano prove su: Stop di `SessionBar` in `Transcribing` (B-1), `Listen` in `Transcribing` (B-2), `onHide()` in `Listening`/`Processing` (B-4), `Stop` dopo `popupVoiceIsContinuedByTheKeyboard` (C-1), `locked = true` in `SessionDictationRuntimeTest`, microfono del campo (`dictateFromField`) a tastiera aperta vs chiusa, `temporaryChat = true` montato in `PampaiSessionOverlay`, e `onLockscreenShown()` tardiva con conversazione attiva.

### N-2 · `voiceLink.incognito` non è Compose `State`
- In `SessionOverlay.kt:244` (`val canvasAllowed = rawCanvas.available && !voiceLink.incognito && !locked`), `voiceLink.incognito` è un `Boolean` ordinario di `FluidVoiceLink` (non `mutableStateOf`). Oggi funziona indirettamente perché `FluidVoiceLink` azzera `canvas = Unavailable` quando riceve `incognito` o alla nuova connessione; aggiungere `&& !temporary` copre anche il fotogramma tra il cambio di `temporaryChat` e il `restartInput()`.

### N-3 · Vetro del foglio e dettagli TalkBack
- **Vetro del foglio (`SessionOverlay.kt:386-387`):** applicare `.background(sheetBackingColor(92 %/100 %))` dopo `.glassSurface(...)` copre quasi del tutto (o del tutto con `dense`) la rifrazione del vetro; intervenendo su B-3 conviene armonizzare lo sfondo del foglio con `FluidDictationGlow`.
- **TalkBack su «Apri» (`SessionOverlay.kt:476-481`):** `Text("Apri")` con `.semantics { contentDescription = "Continua nell'app" }` mantiene sia `Text` sia `ContentDescription` nel nodo semantico; usare `clearAndSetSemantics { contentDescription = "Continua nell'app"; role = Role.Button }` evita la doppia lettura.
- **TalkBack dal secondo turno (`SessionOverlay.kt:389` + `SessionCard.kt:322-328`):** `announce = exchange == null` segue letteralmente il brief (`F8a-brief.md:174`), ma `ExchangeHeader` non ha `liveRegion`, quindi dal secondo turno nella stessa sessione i cambi di stato non vengono annunciati automaticamente.

### N-4 · Deduplicazione per dominio in `SessionSuggestions`
- `SessionSuggestions.kt:95` esegue `distinctBy { it.domain.lowercase() }` sulla stringa grezza e non su `kindOf(it.domain)`: se due app installate usassero alias diversi dello stesso `AppKind` (es. `"meteo"` e `"weather"`), produrrebbero entrambe una bolla.

---

## 4. Esito dei punti controllati

| Area | Punto controllato | Esito | Note / riferimento |
|---|---|---|---|
| Meccanici | `HEAD == 08a198725ae9e5801150dec9f9eebb87db2ff583` | OK | Confermato su ramo `f12/8a-popup`, working tree pulito |
| Meccanici | `git diff --check 784ca511..08a19872` | OK | Exit 0, zero errori whitespace |
| Meccanici | `engine/` @ `2f13ea06…` pulito + `engine-doctor.ps1 -AppRoot .` | OK | `Tutto a posto.` (exit 0), zero modifiche in `engine/` |
| Meccanici | Intatti `core-assistant/schemas/`, `piano.md`, `STATO.md`, `AndroidManifest.xml` | OK | Zero diff, zero nuovi permessi |
| Meccanici | Zero import Compose / `engine-ui` / `engine-ime-link` in `:core-assistant` | OK | Verificato su tutto `core-assistant/src` e `build.gradle` |
| Meccanici | Tutti i nuovi `@Test` `< 50` caratteri | OK | 52/52 nuovi test, lunghezza max 39 caratteri, 0 violazioni |
| Meccanici | `DataStartupWiringTest` / `SessionEntryPoint.remoteCatalogs()` | OK | `RemoteCatalogs` già in `withoutDatabase` (`DataStartupWiringTest.kt:32`) |
| Tappa 1 | Microfono condiviso (`lock`, `generation`, `voiceJob`, `voiceToken`) | DA CORREGGERE | Race su `publish(Idle)` prima di `onNoSpeech`/`onFailure`, `onResult` vs `commitLiveDictation`/`cancelDictation`, doppio tocco P5, `voiceJob` fuori da `lock` (**C-2**); `dictationFlow` non azzerato su `cancel()` (**B-1**) |
| Tappa 1 | `incognito` e `locked` in `startDictation` (`hint = null`, zero cronologia/LLM) | OK | `AssistantRuntime.kt:608`, nessun `enqueue`/Room |
| Tappa 1 | `LiveDictationFormatter.append` (Unicode/accenti, spazi, fine frase, zero punteggiatura) | OK con nota | Accenti italiani (`è`, `à`) e regole P5 corretti; nota su bozza solo-spazi e test mascherati (**N-1**) |
| Tappa 2 | `AriaKeyboardLook` byte-per-byte vs `P-80-modo-aria.md` (chiaro e scuro) | OK | 365 char identici byte per byte; scuro cambia solo `mode:dark` |
| Tappa 2 | Matematica WCAG in `AriaKeyboardLook` / `AriaKeyboardLookTest` | OK | Verificate indipendentemente tutte le 12 coppie (min 4,64:1 chiaro, 4,79:1 scuro; 92 % su nero/bianco 11,33..18,52:1) |
| Tappa 2 | `SessionVoiceBridge` (`Listen` su voce→domanda, `Listen` in `Transcribing`, Stop in `SessionBar`, `onHide`) | BLOCCANTE | **B-1**, **B-2**, **B-4**, **C-1** |
| Tappa 2 | `FluidVoiceLink.sendLevel` solo in `Listening` e fermo in altri stati | OK | `LaunchedEffect(listening, voiceLink)` + guardia `state != Listening` in `FluidVoiceLink.kt:151` |
| Tappa 2 | `AssistantComposer` con `imeLink = null` / integrità `ChatComposer.kt` | OK | `ChatComposer.kt` zero diff; nessuna regressione `.6c` |
| Tappa 2 | `dictationHaloInside` contenuto nella capsula (P7) e `reducedMotion` | OK | `clipPath` sulla sagoma della capsula, `reducedMotion` passato a `rememberFluidDictationGlowHalo` |
| Tappa 3 | `SOFT_INPUT_ADJUST_NOTHING` (API ≥ 30) / `ADJUST_RESIZE` (API 29) e `filterTouchesWhenObscured == false` | OK | `PampaiSession.kt:159, 371-372`, `SessionComposeHost.kt:51-52` |
| Tappa 3 | Layout, coordinate `canvasZone`, `imePadding()` / `ImeBacking`, Z-order e tocchi | BLOCCANTE | Tocchi `WordsKeyboard` / `ImeBacking` / sfondo coerenti; **B-3** (fascio coperto a tastiera chiusa), **C-3** (salto chiusura tastiera su `isImeVisible`), **C-4** (`rootView` vs contenitore Compose) |
| Tappa 3 | `ceiling` di `FluidDictationGlow` (P7) e ripiego P4 (`canvasZone == null` / `incognito`) | OK con correzione | P4 spegne `GlowPlace.Keyboard` e sposta parole sopra il campo; `ceiling` matematicamente corretto una volta allineato a **C-4** |
| Tappa 3 | Blocco schermo (`locked == true` + `onLockscreenShown()` tardiva) | DA CORREGGERE | `locked = true` all'apertura completo (`look = null`, `voice=1`, suggerimenti vuoti, `canvas = null`); `onLockscreenShown()` tardiva incompleta (**C-6**) |
| Tappa 3 | `SessionSuggestions` e `SuggestionIcon` | DA CORREGGERE | Logica priorità e filtro `INSTALLED_OK` corretti; icona stantia al passaggio a `packageName == null` (**C-5**), nota deduplicazione (**N-4**) |
| Tappa 3 | Una sola `FluidAriaMark` animata, 7 stati, `SessionModelControl` PA-06, `SessionNotice`/`SessionCard` `FluidMotion` + `reducedMotion`, `AriaMarkdown` | OK | Verificati; note minori TalkBack (**N-3**) |
| Prove | Qualità dei 52 nuovi test | OK con note | Test sostanziali sul codice reale, ma con lacune e 3 mascherature/tautologie parziali (**N-1**) |
