# Verifica indipendente Giro 2 · `F12.pampai.8a — Il pop-up di Aria, rifatto`

- **Revisore:** verifica indipendente (Giro 2, sola lettura su codice, test e configurazione)
- **Modalità:** **Gradle NV · dispositivo NV** (nessun build, nessun test eseguito, nessun emulatore/dispositivo/adb)
- **Worktree:** `D:\t3-worktrees\pampai\f12-8a` (ramo `f12/8a-popup`)
- **Base (`origin/main`):** `784ca511152c5446e3189f9457e12c3e54d5ceb8`
- **Commit Giro 1:** `08a198725ae9e5801150dec9f9eebb87db2ff583`
- **HEAD verificato (Giro 2):** `8be89dbf2ba3dc4ab43ce22cf961ca1fe1c3f1f1`
- **Engine verificato:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (pulito)
- **Verbale precedente:** `docs/piano-4.0/revisioni/F8a-verifica1-neon.md`

## Verdetto

**`SI UNISCE`**

Tutti i **4 rilievi `BLOCCANTI` (`B-1..B-4`)**, tutti i **6 rilievi `DA CORREGGERE` (`C-1..C-6`)** e tutte le **4 note (`N-1..N-4`)** del Giro 1 risultano chiusi sul codice reale nel commit `8be89dbf2ba3dc4ab43ce22cf961ca1fe1c3f1f1`. I controlli meccanici sul micro-delta `08a19872..8be89dbf` e sull'intero delta `784ca511..8be89dbf` sono tutti verdi, le firme MockK e i 16 nuovi test di regressione (68 `@Test` complessivi, lunghezza massima 39 caratteri) sono coerenti con il codice di produzione, e non emergono regressioni su concorrenza, layout, tocchi o semantica. Restano due osservazioni minori non bloccanti annotate in § 4.

---

## 1. Controlli meccanici (`08a19872..8be89dbf` e `784ca511..8be89dbf`)

| Controllo | Esito | Evidenza |
|---|---|---|
| `HEAD == 8be89dbf2ba3dc4ab43ce22cf961ca1fe1c3f1f1` | OK | Confermato su ramo `f12/8a-popup`, working tree pulito prima del verbale |
| `git diff --check 08a19872..8be89dbf` | OK | Exit 0, zero errori whitespace |
| `git diff --check 784ca511..8be89dbf` | OK | Exit 0, zero errori whitespace |
| `engine/` @ `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` pulito | OK | `git -C engine rev-parse HEAD` esatto, `git -C engine status --short` vuoto |
| File protetti invariati (`core-assistant/schemas/`, `piano.md`, `STATO.md`, `AndroidManifest.xml`, `ChatComposer.kt`) | OK | Zero diff sull'intero range `784ca511..8be89dbf` |
| Zero import Compose / `engine-ui` / `engine-ime-link` in `:core-assistant` | OK | Verificato su tutto `core-assistant/` (solo 3 commenti KDoc esplicativi in file preesistenti, zero import o dipendenze Gradle) |
| Tutti i `@Test` aggiunti `< 50` caratteri | OK | 68/68 `@Test` nei 7 file di test toccati, lunghezza massima 39 (`emptyDraftCapitalizesWithoutPunctuation`), 0 violazioni |
| Riferimento `P-80-modo-aria.md` | OK | Presente e intatto (riga 17, 383 caratteri = 365 aspetto + `,dev.pampa.voice=1`) |

---

## 2. Verifica chiusura dei 4 `BLOCCANTI` del Giro 1

### B-1 · CHIUSO — Stop in `SessionBar` durante `Transcribing`, `voiceToText()`, `cancel()` e cancellazione esterna
- **Codice verificato:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:416-426, 530-537, 589-599`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantRuntime.kt:569-574, 682-685`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionVoiceBridge.kt:80-93`
- **Esito:** `SessionController.cancel()` (invocato dallo Stop di `SessionBar.kt:104` durante `Transcribing`) e `voiceToText()` azzerano sincronamente `dictationFlow.value = false` e `dictationIncognito = false` incrementando `dictationToken` e `draftGeneration` sotto `dictationLock`. Su cancellazione esterna (`runtime.cancel()` / nuovo ascolto), sia `AssistantRuntime.startDictation` sia il percorso promosso in `startListening` invocano `onCancelled` nel `catch (e: CancellationException)`, che chiama `onDictationCancelled(token)` per azzerare `dictationFlow`. Di conseguenza `SessionVoiceBridge.sync(Cancelled, dictationActive = false)` invia sempre `FluidVoiceState.Idle` alla tastiera, sbloccandola da `processing`.
- **Prove:** `SessionImeLinkTest.barStopInTranscribingSendsIdle`, `SessionDictationRuntimeTest.cancelInvokesOnCancelledCallback`.

### B-2 · CHIUSO — Comando `Listen` durante `AssistantState.Transcribing`
- **Codice verificato:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:445-449`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionVoiceBridge.kt:63-77`
  - `engine/engine-ime-link/src/main/kotlin/dev/antigravity/fluidengine/imelink/FluidVoiceLink.kt:131-141, 191-195`
- **Esito:** Quando `liveState() == AssistantState.Transcribing`, `SessionController.startDictation()` distingue nettamente i due casi: restituisce `AlreadyListening` se `dictationFlow.value == true` (nostra dettatura in trascrizione) e `Busy` altrimenti (voce→domanda del pop-up). In `SessionVoiceBridge.reply()`:
  - su `Busy` chiama `link.setState(FluidVoiceState.Error, FluidVoiceError.Busy)`;
  - su `AlreadyListening` controlla `controller.liveState()`: su `Transcribing` chiama sempre `link.setState(FluidVoiceState.Processing)` (che in `FluidVoiceLink.kt:139-140` incrementa `stateChanges` e invia sempre `dev.pampa.voice.state`, anche se lo stato era già `Processing`); su `Listening` delega a `setState` o al fallback `FluidVoiceLink.kt:195`; su altro stato invia `Error(Unavailable)`.
  Nessun caso può più scadere sul timeout `ListenReplyTimeoutMillis` (1 s).
- **Prove:** `SessionImeLinkTest.listenInTranscribingRepliesAtOnce` (copre entrambi i rami).

### B-3 · CHIUSO — `FluidDictationGlow` a tastiera chiusa (`GlowPlace.Sheet`) dentro il foglio
- **Codice verificato:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionOverlay.kt:356-375, 392-470`
  - `engine/engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/voice/FluidDictationGlow.kt:170-200`
  - `engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidVoiceGlowStyle.kt:47-52`
- **Esito:** Lo Strato 3 full-screen con `ceiling` è ora riservato al solo `GlowPlace.Keyboard` (`keyboardGlow = plan.glow == GlowPlace.Keyboard && canvasZone != null`). Per `GlowPlace.Sheet`, `FluidDictationGlow` (`layer = FluidDictationGlowLayer.Under`, `edge = Bottom`) è collocato **dentro** il `Box` del foglio, dopo `.glassSurface(...)`, `.background(sheetBackingColor(...), sheetShape)` e `.clip(sheetShape)`, e **sotto** la `Column` del contenuto. Lo stile imposta `cornerRadius = if (imeVisible) 0.dp else FluidRadius.Sheet`, allineato a `sheetShape` anche in dissolvenza all'apertura tastiera. I tag `SessionOverlayTags.Glow` dei due strati sono mutuamente esclusivi.
- **Prove:** `SessionUiRefactorTest.sheetGlowLivesInsideTheSheet`, `SessionImeLinkTest.closedKeyboardGlowRisesFromTheSheet`.

### B-4 · CHIUSO — Invio sincrono di `FluidVoiceState.Idle` su `onHide()`
- **Codice verificato:**
  - `app/src/main/kotlin/dev/pampa/pampai/assist/PampaiSession.kt:260-271`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:76-77, 326-345`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionOverlay.kt:234-242`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionVoiceBridge.kt:122-127`
- **Esito:** `SessionOverlay` registra `controller.onHiding = { bridge.onSessionClosing() }` in `DisposableEffect(controller, bridge)` (e lo richiama anche in `onDispose`). `PampaiSession.onHide()` chiama `controller?.onHide()` **prima** di `host.pause()` e `super.onHide()`. `SessionController.onHide()` chiama `runtime.cancelListening()` e poi `onHiding?.invoke()` sincronamente, che manda subito `FluidVoiceState.Idle` tramite `FluidVoiceLink.setState(Idle)` se lo stato è `Listening` o `Processing` (senza sovrascrivere `Done` o `Error`), mentre `view` ed `enabled` sono ancora agganciati.
- **Prove:** `SessionImeLinkTest.onHideDuringVoiceSendsIdleSync` (verifica invio sincrono senza `advance()`).

---

## 3. Verifica chiusura dei 6 `DA CORREGGERE` e delle 4 `NOTE` del Giro 1

### C-1 · CHIUSO — Promozione coerente di `startVoice()` su `Listen` dalla tastiera
- **Codice verificato:** `AssistantRuntime.kt:542-555, 569-590, 601-614`, `SessionController.kt:450-472`, `SessionVoiceBridge.kt:65-72`.
- **Esito:**
  - Con `!incognito`, `SessionController.startDictation` promuove lo stesso ascolto tramite `runtime.promoteListeningToDictation` senza aprire un secondo microfono: in `AssistantRuntime.startListening`, il ramo `redirect != null` consegna il risultato a `redirect.onResult` (scrivendo in `draft` + `Done`, mai `enqueue`), il silenzio a `redirect.onNoSpeech` (`Error(NoSpeech)`), gli errori STT a `redirect.onFailure` (`Error(mapVoiceError)`), e le cancellazioni a `redirect.onCancelled`. Anche P5 (`commitLiveDictation`) resta 100 % coerente (`draft` + `Done`).
  - Con `incognito == true` (sia da `startVoice` sia da dettatura non-incognito, grazie a `reuseDictation = dictationFlow.value && (dictationIncognito || !incognito)`), ricade su `runtime.startDictation(incognito = true)` che chiude l'ascolto precedente con `previous?.cancelAndJoin()` e riapre con `hint = null`; `FluidVoiceLink.kt:195` rimanda subito `listening` se `link.state` era già `Listening`.
- **Prove:** `SessionDictationRuntimeTest.promoteListeningRedirectsToDictation`, `SessionImeLinkTest.keyboardStopAfterPopupVoiceWritesDraft`.

### C-2 · CHIUSO — Eliminazione race condition in `AssistantRuntime` e `SessionController`
- **Codice verificato:** `AssistantRuntime.kt:513-594, 642-724`, `SessionController.kt:71-75, 216-220, 450-578`.
- **Esito:**
  - `onNoSpeech()` e `onFailure()` vengono eseguiti **prima** di `publish(token, AssistantState.Idle)`, protetti da `isCurrent(token)`, sia in `startDictation` sia nel ramo promosso di `startListening`.
  - `voiceJob` è creato con `CoroutineStart.LAZY` e assegnato dentro `synchronized(lock)` in entrambi `startListening` e `startDictation`, avviato con `job.start()` subito dopo il rilascio del lock.
  - `cancelListening()` verifica `voiceToken != generation || current.isCompleted` sotto `lock`.
  - `SessionController` serializza bozza, token e flag con `dictationLock`, `dictationToken` e `@Volatile draftGeneration`/`visible`/`locked`; verificata l'assenza di lock inverso fra `dictationLock` e `AssistantRuntime.lock` (tutti i callback in `AssistantRuntime` sono invocati fuori da `lock` -> zero deadlock).
  - `commitLiveDictation()` verifica `liveState() is Listening || Transcribing` sotto `dictationLock`, avanza `dictationToken`/`draftGeneration` e chiama `runtime.cancelListening()` prima di accodare, bloccando doppi tocchi rapidi e `onResult` in volo.
- **Prove:** `SessionDictationRuntimeTest.noSpeechAndFailureRunBeforeIdle`, `SessionImeLinkTest.doubleTapLiveWordsCommitsOnlyOnce` (con `clearPartialOnCancel = false`).

### C-3 · CHIUSO — Animazione di chiusura tastiera senza salti
- **Codice verificato:** `SessionOverlay.kt:344-352, 379-385`.
- **Esito:** Sul dispositivo reale (`testIme == null`), `ImeBacking` resta montato su `Modifier.windowInsetsBottomHeight(WindowInsets.ime)` (altezza 0 a tastiera chiusa) e `anchor` usa sempre `Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))` in entrambi i rami `imeVisible`. Sia il fondo sotto tastiera sia il foglio accompagnano fluidamente la discesa fino a `0 px`.

### C-4 · CHIUSO — Coordinate di `SessionWindowGeometry.of(coordinates, context)`
- **Codice verificato:** `SessionOverlay.kt:142-150, 280-283`, `FluidVoiceLinkContract.kt:251-263`.
- **Esito:** `SessionWindowGeometry.of(coordinates, context)` usa `coordinates.positionOnScreen()` e `coordinates.size` del `Box` esterno Compose in `onGloballyPositioned`, allineando esattamente `canvasZone.topPx` al sistema di coordinate locali di `ceiling` e `offset`.

### C-5 · CHIUSO — Eliminazione icona stantia in `SuggestionIcon`
- **Codice verificato:** `SessionSuggestions.kt:185-189, 220-236`.
- **Esito:** `SessionSuggestionsRow` usa `key(suggestion.id)` per ogni `SuggestionBubble`, e `SuggestionIcon` azzera `value = null` all'inizio del blocco `produceState` prima di `val name = suggestion.packageName ?: return@produceState`.

### C-6 · CHIUSO — Isolamento completo su `onLockscreenShown()` tardiva
- **Codice verificato:** `SessionController.kt:223-255`.
- **Esito:** `init` (posizionato dopo l'inizializzazione di tutti i campi, sicuro anche su `Dispatchers.Main.immediate`) osserva `screen.state` e invoca `isolateForLockscreen()` su `snapshot.lockscreen && visible`. Con guardia `alreadyLocked`, esegue la pulizia completa: `voicePreparation.cancel()`, reset sotto `dictationLock`, `runtime.cancel()` (se busy della sessione) o `runtime.cancelListening()`, `runtime.selectSessionConversation(null)`, svuotamento di `draft`, `attachmentsFlow`, `notice`, `selecting`, e notifica sincrona `onHiding?.invoke()`.
- **Prove:** `SessionImeLinkTest.lateLockscreenClearsSessionAndDraft`.

### N-1..N-4 · CHIUSE
- **N-1:** `LiveDictationFormatter.append` gestisce `draft.isBlank()` senza lasciare spazi in testa; rimosse le post-elaborazioni `.trim()`/`.replace("  ", " ")` in `LiveDictationFormatterTest`; rimossa la tautologia su `announce` in `SessionUiRefactorTest` (con nuova prova `pearlMutesWhenCardShowsStatus`); `assertNotNull(doc)` in `AriaKeyboardLookTest`; aggiunti 16 test mirati (totale 68) inclusi `lockedDictationSendsNoHint`, `fieldMicDictatesWhenKeyboardOpen`, `temporaryChatSetsFlagAndDropsCanvas`.
- **N-2:** `canvasAllowed` include `&& !temporary` (`SessionOverlay.kt:261`), verificato da `SessionImeLinkTest.temporaryChatSetsFlagAndDropsCanvas`.
- **N-3:** Pulsante «Apri» (`SessionOverlay.kt:525-540`) usa `semantics(mergeDescendants = true) { contentDescription = "Continua nell'app" }` sul `Box` e `clearAndSetSemantics { }` sul `Text("Apri")` (verificato da `openButtonHasSingleTalkBackLabel`); `ExchangeHeader` (`SessionCard.kt:330`) aggiunge `liveRegion = LiveRegionMode.Polite` e `cardShowsStatus` (`SessionOverlay.kt:402-403`) coincide 1:1 con `SessionCard.kt:236-239`, garantendo annunci senza doppioni anche dal secondo turno.
- **N-4:** `SessionSuggestions.kt:97` deduplica su `kindOf(it.domain)?.name ?: it.domain.trim().lowercase()`, verificato da `SessionSuggestionsTest.domainAliasesDeduplicateToOneBubble`.

---

## 4. Osservazioni minori (non bloccanti)

1. **`SessionImeLinkTest.lateLockscreenClearsSessionAndDraft` (`SessionImeLinkTest.kt:429`):** `rig.conversation.value = 42L` è impostato dentro `mount { rig -> ... }`, che viene eseguito prima di `rig.controller.onShow(startVoice = false, locked = false)` (riga 87). Alla prima apertura `continues == false`, quindi `onShow` azzera `rig.conversation.value` tramite `runtime.selectSessionConversation(null)` (ora mockato in `SessionOverlayRig.kt:152`) già prima di `rig.screen.setLockscreen(true)`. Il codice di produzione (`SessionController.isolateForLockscreen()` a riga 249) è corretto, e nel test `draft`, `attachments`, `lockedState` e bolle vengono comunque azzerati dal blocco tardivo; spostare `rig.conversation.value = 42L` dopo `mount { ... }` (accanto a `draft.value = "bozza segreta"`) renderebbe pienamente discriminante anche l'asserzione su `rig.conversation.value`.
2. **Finestra teorica su `onCancelled` in `AssistantRuntime.kt:526, 655`:** `previous?.cancelAndJoin()` si trova fuori dal blocco `try { ... } catch (e: CancellationException)` (giustamente rispetto a `stt.reset()`, che spetta al job precedente). In caso di cancellazione esterna (`runtime.cancel()` dall'app) nel breve intervallo prima dell'ingresso nel `try`, `onCancelled()` non verrebbe invocato. Tutte le cancellazioni originate dal controller (`cancel`, `cancelDictation`, `voiceToText`, `onHide`, `isolateForLockscreen`) azzerano comunque `dictationFlow` sincronamente e non ne sono interessate.
