# Report · F12.pampai.8a — Il pop-up di Aria, rifatto

- **Ramo:** `f12/8a-popup`, da `7a0c97d4` (brief e `engine-ime-link` abilitato, sopra `main@784ca511`). Lavoro sulla Cloud VM
  (`/home/builder/PampAI`, build unica `-Ppampai.buildRoot=/home/builder/pampai-build/active`, sempre via `gradle-slots` con
  `--no-daemon --no-watch-fs --max-workers=2`). La vecchia `pampai-build/main-verify` è stata rimossa prima di cominciare.
- **Engine:** R38 `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`, non toccato (`git -C engine status --short` vuoto).
- **Fermi:** Room `v15` (`core-assistant/schemas/` intatto), `piano.md`, `STATO.md`, `AndroidManifest.xml` (nessun permesso
  nuovo), `main`. `local.properties` mai letto.
- **In breve:** il pop-up resta quello di prima nel ciclo di vita (reindirizzamento, `DataStartup` pigro, R10, `expandToApp`,
  ritaglio, `onChip`, blocco schermo, PA-03, PA-06, DC-3, DC-4) e cambia nell'aspetto e nella voce: finestra che non si
  ridimensiona, «modo Aria» con la Fluid Keyboard (variante B), dettatura unica con un microfono solo, parole dal vivo K-14
  nella zona dei tasti o sopra il campo, fascio P-78 con `ceiling` (P7), Perla viva unica, bolle dei suggerimenti.

## 1. I commit

| Commit | Cosa copre |
|---|---|
| `ff276a0` | **Tappa 1** · `AssistantRuntime.startDictation` (stesso `lock`/generazione/`voiceJob`/`DualSttEngine` di `startListening`), `LiveDictationFormatter` (P5), `SessionDictationRuntimeTest`, `LiveDictationFormatterTest` |
| `2ccfcc7` | **Tappa 2a** · `AriaKeyboardLook` (variante B via `FluidKeyboardLook`, colori del foglio, contrasto WCAG), `AriaKeyboardLookTest` |
| `9d5c0c0` | **Tappe 2b + 3** · `SessionController`, `SessionVoiceBridge`, `AssistantComposer` / `SessionBar`, `SessionOverlay` a strati, `SessionSuggestions`, `AriaSessionMark`, `SessionNotice` / `SessionCard` su `FluidMotion`, `PampaiSession` / `SessionEntryPoint` / `SessionComposeHost`; prove UI |
| (questo) | il report |

## 2. Le decisioni

1. **Una dettatura, un microfono.** `startDictation` del runtime apre lo stesso `voiceJob` di `startListening`: un ascolto
   vecchio si chiude (`cancelAndJoin`) prima che parta il nuovo, un turno del modello in corso non si sostituisce (torna
   `false` → `FluidVoiceError.Busy`). Il risultato va al richiamo **prima** di `Idle` e non diventa mai una domanda. Con
   `incognito` **e** a telefono bloccato `hint = null` (niente vocabolario). Il controller controlla lo stato **di adesso**
   (`liveState()`, non lo `StateFlow` che arriva un giro dopo): se Aria sta già ascoltando (anche una domanda a voce aperta
   dal pop-up) risponde `AlreadyListening` e la tastiera continua quell'ascolto.
2. **Fine della dettatura come stato, non come eventi.** Invece di due `SharedFlow` (`dictationCompleted`, `voiceLinkError`)
   il controller espone `dictationOutcome: StateFlow<DictationOutcome(serial, error)>`, scritto prima che il runtime torni a
   `Idle`. `SessionVoiceBridge.sync` lo consuma prima di mandare `idle`: la tastiera non riceve mai `idle` sopra un `done` o
   un `error` (con due flussi l'ordine fra i raccoglitori non era garantito). Il brief lo consentiva («o stato pulito»).
3. **`SessionVoiceBridge`** è il `FluidVoiceLink.Listener`: `listen` → dettatura (o errore subito, la tastiera aspetta 1 s);
   `stop` → `stopVoice` (trascrive e scrive nel campo, poi `done`); `cancel` → `cancelDictation` e `idle`; il tocco sulle
   parole (P5) → `commitLiveDictation` e `done` diretto da `listening` o `processing`; livello verso la tastiera solo in
   ascolto (il modulo lo limita a 20/s). `processing` non torna mai sopra un `done` già mandato.
4. **Dove stanno parole e fascio** lo decide `SessionVoicePlan` (puro, provato): tastiera trasparente con zona →
   fascio sotto la tastiera con `ceiling = canvasZone.topPx` e parole nella zona; tastiera aperta senza zona (coprente,
   incognito, v1.0, non Pampa) → **nessun** fascio di PampAI (P4) e parole sopra il campo; tastiera chiusa → fascio dal
   fondo in ascolto/trascrizione e mentre Aria elabora (`Classifying`, `Working`, `WaitingRateLimit`, `SwitchingProvider`,
   `processing = true`), parole sopra il campo. In incognito o bloccato la zona non è mai di PampAI.
5. **La finestra.** `SOFT_INPUT_ADJUST_NOTHING` da Android 11. **Su Android 10** (minSdk 29) resta `ADJUST_RESIZE`: lì gli
   inset della tastiera arrivano solo ridimensionando, e senza il pop-up finirebbe sotto la tastiera; la zona dei tasti
   allora non è coperta (`zoneInWindow` → `null`) e vale il ripiego P4. `SessionComposeHost` e la sua `ComposeView` mettono
   esplicitamente `filterTouchesWhenObscured = false` (P-80 vincolo 2, K-14). La geometria della finestra per
   `zoneInWindow` si legge da `View.getLocationOnScreen` + `WindowManager.maximumWindowMetrics`; le prove la iniettano
   (`SessionWindowGeometry`, con `imeBottom`). L'inset animato della tastiera si legge solo mentre la zona è disponibile,
   così l'apertura della tastiera non ricompone il pop-up a ogni passo.
6. **Il foglio.** Vetro + `under[0]` al 92 % (pieno con «Riduci trasparenza» o contrasto alto), e lo stesso colore in un
   rettangolo sotto la tastiera (`windowInsetsBottomHeight(WindowInsets.ime)`); a tastiera aperta il foglio tocca la
   tastiera senza margini e con gli angoli bassi a 0 (`top:0;seam:none`). Il rettangolo prende i tocchi che la tastiera
   lascia passare: un tocco nella zona dei tasti non chiude il pop-up.
7. **Il campo** è quello in linea della .6c (`inlineField = true`), con `imeLink` → `FluidImeLinkHost` + un `BasicTextField`
   identico a `FluidComposerField` ma con `link.keyboardOptions(KeyboardOptions(imeAction = Send))`. Segnaposto
   «Scrivi ad Aria…» (proposta P-80), «Ti ascolto…»/«Scrivo…» in voce. Il campo **non** lascia più il posto alla riga
   della voce: le parole le mostra `FluidLiveDictationText`. Il microfono del campo a tastiera aperta detta nel campo
   (`dictateFromField`), a tastiera chiusa chiede ad Aria a voce come prima. L'alone del campo è
   `rememberFluidDictationGlowHalo` **ritagliato sul contorno della capsula** (`dictationHaloInside`): non esce mai nella
   fascia della barra. `ChatComposer` non cambia (parametri nuovi con default `null`).
8. **L'intestazione:** Perla (`AriaSessionMark`, `FluidAriaMarkDefaults.Small`, `state.ariaState()`, `level` dal microfono,
   `animated = true`, `announce = exchange == null`), «Aria», `SessionModelControl` (PA-06 intatto) che prende lo spazio
   rimasto, «Apri» (TalkBack: «Continua nell'app», 48 dp, una riga), «Chiudi Aria» 48 dp. Col testo al 200 % «Apri» e
   «Chiudi» tengono i loro 48 dp (il modello si stringe).
9. **Le bolle** (`SessionSuggestions.build`, puro): bloccato → `emptyList()` (anche se il sistema dice dopo che lo schermo
   bloccato è davanti); schermo → l'app in primo piano se collegata + «Riassumi lo schermo»; app `INSTALLED_OK`, una per
   dominio (`meteo`, `cv`/`classeviva`, `trasporti`, `quaderno`, `mail`, `fluidify`, `archive`, `store`, altrimenti
   «Chiedi a …»); sotto tre bolle, al più due di sistema («Metti un timer», «Che tempo fa?» se non c'è un'app meteo). Al
   più 4. Icona vera dal `PackageManager` letta fuori dal filo principale, simbolo di ripiego. Un tocco → `controller.ask`.
10. **`SessionController`** resta compatibile: un solo parametro nuovo in coda (`connectedApps`, default vuoto). In più
    `lockedState` (anche da `ScreenContextStore.setLockscreen` durante l'apparizione: in quel caso diventa bloccato anche
    `locked` delle domande, direzione più prudente), `dictationActive`, `temporaryChat` (pronto per
    `IME_FLAG_NO_PERSONALIZED_LEARNING`), `dictationOutcome`, `startDictation`, `commitLiveDictation`, `cancelDictation`,
    `mapVoiceError` (sui `FailureKind` veri dell'engine: `MICROPHONE` → `Busy`/`MicDenied`, `NETWORK`/`TIMEOUT` → `Network`,
    il resto → `Unavailable`), `liveState`.
11. **Movimento:** `SessionNotice` su `FluidMotion.fadeIn/fadeOut` + `intSize(DampingChrome, ResponseSnappy)`;
    `SessionNotice` e i chip di `SessionCard` con `EnterTransition.None`/`ExitTransition.None` col movimento ridotto.
12. **TalkBack:** la Perla annuncia lo stato solo senza card (niente doppioni con la riga di stato della card); le parole
    dal vivo sono un pulsante col testo come nome (lo dà il componente); la nota resta senza `liveRegion` (con un errore
    lo dice già la Perla).

## 3. I file

- `core-assistant`: `runtime/AssistantRuntime.kt` (`startDictation`), `voice/LiveDictationFormatter.kt` (nuovo). Nessun
  import di Compose, `engine-ui` o `engine-ime-link` (verificato con `grep`).
- `feature-assistant/session`: `AriaKeyboardLook.kt`, `SessionSuggestions.kt`, `SessionVoiceBridge.kt` (nuovi);
  `SessionController.kt`, `SessionOverlay.kt`, `SessionBar.kt`, `SessionNotice.kt`, `SessionCard.kt`, `SessionComposeHost.kt`.
- `feature-assistant/chat`: `AssistantComposer.kt` (`imeLink`, `dictationHalo`, `LinkedComposerField`), `AriaMark.kt`
  (`AriaSessionMark`, `AriaPearlTags.Session`/`State`).
- `app`: `assist/PampaiSession.kt` (`sessionSoftInputMode`, `connectedApps`), `assist/SessionEntryPoint.kt`
  (`remoteCatalogs()`, già nell'elenco `withoutDatabase`).
- Prove nuove: `SessionDictationRuntimeTest` (8), `LiveDictationFormatterTest` (6), `AriaKeyboardLookTest` (7),
  `SessionSuggestionsTest` (6), `SessionImeLinkTest` (16), `SessionUiRefactorTest` (7), `SessionWindowModeTest` (2); banco
  comune `SessionOverlayRig.kt` (runtime finto, tastiera Pampa firmata con un'ombra di `hasSigningCertificate`). Tutti i
  nomi `@Test` sotto i 50 caratteri (il più lungo: 39).

## 4. Il contrasto (WCAG 2.x, misurato dalla prova)

La riga chiara scritta dal modulo è **identica carattere per carattere** a `P-80-modo-aria.md` (365 caratteri d'aspetto,
383 con `,dev.pampa.voice=1`); la prova la confronta anche con la riga letta dal file. In scuro cambia solo `mode:dark`, e
il lettore della tastiera la rilegge uguale, senza chiavi ignorate. Il campo vero del pop-up emette proprio quella riga
nell'`EditorInfo` (chiaro e scuro).

| `ink` sopra | chiaro `#141925` | scuro `#FFFFFF` |
|---|---|---|
| `under[0]` foglio | `#E4DFF4` **13,52:1** | `#16141F` **18,20:1** |
| `under[1]` | `#9774F2` **5,10:1** | `#5F449A` **7,55:1** |
| `under[2]` | `#5E7AF2` **4,64:1** (minimo chiaro) | `#3B4E9A` **7,66:1** |
| `under[3]` | `#49C0B7` **7,95:1** | `#247F79` **4,79:1** (minimo scuro) |
| foglio 92 % su nero | `#D2CDE0` **11,33:1** | `#14121D` **18,52:1** |
| foglio 92 % su bianco | `#E6E2F5` **13,85:1** | `#292731` **14,70:1** |

Tutti ≥ 4,5:1; i minimi coincidono con quelli dichiarati da P-80 (4,64 e 4,79). La luce del campo, ritagliata nella
capsula, non entra nella fascia della barra; il fascio di PampAI è spento fino al `top` della zona (`ceiling`, P7).

## 5. Markdown (P-42)

La risposta della sessione passa da `ResponseBody` (`chat/AnswerBody.kt`), che usa **solo** `AriaMarkdown.shown(...)`,
`AriaMarkdownOptions` e `AriaArrival`, come la chat: nessuna seconda copia nel pop-up. **I blocchi personalizzati di P-42
non ci sono ancora in R38** (nessun riferimento nell'engine a `2f13ea06`): la decisione sui due posti del Markdown resta
quella della .6b1 e si chiuderà quando P-42 arriva (il punto d'ingresso è `AriaMarkdown.kt`).

## 6. La verifica

### 6.1 Prove (fresche, `--rerun`, cartelle XML svuotate prima)

`:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest --rerun`, `HEAD = 9d5c0c0`:

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---|---|---|---|---|
| `core-assistant` | 154 | 1211 | 0 | 0 | 0 |
| `feature-assistant` | 105 | 734 | 0 | 0 | 0 |
| `app` | 19 | 140 | 0 | 0 | 0 |

Rispetto alla base `7a0c97d` (1197 / 698 / 138) le prove in più sono esattamente le nuove: +14, +36, +2.

**Nota onesta su `CropOnlyTest.cropDialogCancelConfirmWorksInModalRoot`.** Nelle due esecuzioni complete precedenti, sullo
stesso codice, questa prova è fallita («Annulla modifiche» non visibile dopo `advanceTimeBy(500)`); da sola passa (2/2), e
passa anche con le stesse 35 classi della sua fork nello stesso ordine. Rieseguendo **lo stesso comando completo sulla base
`7a0c97d`** (nessuna modifica di questa tappa) fallisce allo stesso modo: è un'instabilità di tempi sotto carico (le prove
di `:core-assistant` e `:app` girano in parallelo), già presente prima, non legata al pop-up (`CropDialog` non è stato
toccato). L'esecuzione finale qui sopra è verde per intero. `MemoryClassificationIntegrationTest` non ha dato il noto flake.

### 6.2 Build e controlli statici

`:app:assembleDebug :app:assembleProva :app:lintDebug :app:lintVitalProva :app:verificaMetodiDexDebug
:app:verificaMetodiDexProva` — **BUILD SUCCESSFUL** (7 min 29 s):

| Task | Esito |
|---|---|
| `assembleDebug` | ok — `app-debug.apk` (140,2 MB) |
| `assembleProva` | ok — `app-prova.apk` (22,5 MB) |
| `lintDebug` | ok — **0 errori**, 42 avvisi, 1 suggerimento; nei file toccati solo due `UseKtx` su righe preesistenti di `PampaiSession.kt` (152 `ColorDrawable`, 355 `Uri.parse`, entrambe del 06/09) |
| `lintVitalProva` | ok |
| `verificaMetodiDexDebug` | ok — metodo più grande 28 949 unità (BouncyCastle, soglia 60 000); di PampAI 11 280 (`ResearchRunner.runTranche`, soglia 20 000) |
| `verificaMetodiDexProva` | ok — metodo più grande 10 982 unità (`AiOrchestrator.askInternal`); di PampAI 6 332 (`ResearchRunner.runTranche`) |

### 6.3 Controlli meccanici

- `git diff --check origin/main..HEAD`: pulito (exit 0).
- `engine/` a `2f13ea06…` e pulito; `core-assistant/schemas`, `piano.md`, `STATO.md`, `AndroidManifest.xml` senza modifiche.
- `:core-assistant` senza Compose, `engine-ui` o `engine-ime-link`.
- `DataStartupWiringTest` verde (9/9): `SessionEntryPoint.remoteCatalogs()` ammesso da `withoutDatabase`.

## 7. Cosa resta fuori

- La prova sul telefono che il tocco arrivi a PampAI attraverso la tastiera (la fa la tastiera nei turni dell'engine con
  il pop-up vero), il microfono reale e i Samsung senza sfocatura fra finestre: qui tutto è Robolectric, nessun dispositivo.
- La lettura delle impostazioni della voce dal provider della tastiera (`settings`, § 5 del contratto) non è collegata:
  il pop-up ignora `onSettingsChanged` (nessun vocabolario dal provider in questa tappa).
- Chat temporanee nel pop-up: il segnale `temporaryChat` e `IME_FLAG_NO_PERSONALIZED_LEARNING` sono pronti e provati, ma
  il pop-up oggi non ne apre.
- Animazioni nuove della Perla (K-11 della tastiera) e blocchi di P-42: dopo la R38.
