# Brief · F12.pampai.6c · Il campo

> **Ramo:** `f12/6c-campo` · **Worktree:** `D:\t3-worktrees\pampai\f12-6c` · **Build root:** `D:/pampai-build/f12-6c`
> **Base:** `main@1ee5fe46` (include Fluid Engine 4.0 R38 `v4.0.0-r38` @ `2f13ea06` e `F12.pampai.6b3`)
> **Riferimenti:** `docs/piano-4.0/piano.md` (§ 3.4, § 5 `F12.pampai.6c` righe 787–804), `docs/piano-4.0/esplorazione/aria-minimale.md`, `docs/piano-4.0/esplorazione/aria-icone-vetro.md`, `docs/piano-4.0/esplorazione/03-piano-chat-moderna.md` (`C7`, `C10`), `docs/piano-4.0/brief-comune.md`

---

## Regole immutabili (da non violare mai)

1. **`engine/` NON si modifica mai** (deve restare pulito su `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`).
2. **ZERO `git push`** su nessun remoto. Non toccare `main`, altri worktree, né dispositivi/emulatori.
3. **`local.properties`:** non leggerlo, non stamparlo, non citarne valori.
4. **Room resta v15:** **0 modifiche** a `core-assistant/schemas/` e nessuna migrazione nuova. Ogni nuovo flag UI (es. suggerimento una tantum C7) va in `PampaiSettingsStore` (DataStore).
5. **`:core-assistant` resta privo di Compose** e di moduli UI (`engine-ui`, `engine-media`, `engine-editor`, `engine-scan`): quei moduli vanno solo in `:feature-assistant` (e tema scanner in `:app` se necessario).
6. **Non modificare** `docs/piano-4.0/piano.md` né `docs/piano-4.0/STATO.md`.
7. **Garanzie invarianti:**
   - `AskInput(strictToolExecution = true)` (PA-03) intatto su tutti i percorsi.
   - **Nessun pollice** (DC-4), **nessun «Pensa di più»** (DC-3; PA-12 invariata).
   - **PA-06 («Solo modelli gratuiti»):** 0 POST a pagamento anche con la pillola «Cerca sul web» accesa (su OpenRouter `freeOnly` blocca il plugin web a pagamento e `cerca_web` ripiega sul motore pubblico gratuito).
   - **Prompt di sistema fisso intatto byte per byte** (sotto i 1.300 gettoni): la pillola «Cerca sul web» aggiunge **solo** una riga nel `turnContext` in coda (`PromptBuilder.buildTurnContext`).
   - **Overlay di sistema (`PampaiSessionService` / `SessionOverlay`):** conserva `AssistantComposer(inlineField = false)` intatto (si rifà in `.8a`, NON qui).
   - **Tutti i nuovi `@Test` devono avere nome `< 50` caratteri** (evita limiti path Windows).
8. **Gradle:** sempre tramite `gradle-slots` (`gradle_prepare` + `node C:/Users/casua/gradle-mcp/src/runner.ts`), sempre dalla cartella `D:\t3-worktrees\pampai\f12-6c`, sempre con `--no-daemon --no-watch-fs --max-workers=2 -Ppampai.buildRoot=D:/pampai-build/f12-6c` e `--rerun` esplicito dopo ogni task di test. Non mettere `$ErrorActionPreference = 'Stop'` prima di `node runner.ts`.

---

## Obiettivi di lavoro (organizzati in tappe / commit puliti)

### Tappa 1 · Core `C7` («Cerca sul web» obbligatoria + architettura «Cosa vuoi fare» + hint una tantum)

1. **Modello pulito ed estensibile in `:core-assistant`:**
   - Definire il tipo delle azioni del campo (`ComposerAction` / `ComposerActionKind`), con **`WebSearch`** attivo ora e struttura pronta per accendere in futuro `Chart` (`.21a`), `Page` (`.21b`), `Image` (`.25`), `LiveVoice` (`.26`) senza mostrare voci finte o disabilitate oggi. **Zero «Pensa di più»** (DC-3).
   - Aggiungere `forceWebSearch: Boolean = false` a `AssistantRequest`, `PromptContext`, `QueuedQuestion`.
2. **Contesto in coda (`PromptBuilder.kt`) e precaricamento (`AssistantEngine.kt`):**
   - `PromptBuilder.buildSystem(p)` resta **identico byte per byte**.
   - In `PromptBuilder.buildTurnContext(p)` (prima di `MEMORY_HEADER`): se `p.forceWebSearch` è vero, aggiungere una riga chiara e concisa:
     `Richiesta dell'utente: cerca sul web prima di rispondere (usa cerca_web per dati aggiornati e cita le fonti).`
   - In `AssistantEngine`: quando `request.forceWebSearch` è vero, assicurarsi che il gruppo `PampaiGroup.WEB` (`cerca_web`, `leggi_pagina`) sia già caricato negli strumenti attivi del turno (la ricerca automatica resta identica quando `forceWebSearch == false`).
   - Verificare `WebTools.kt` (`CercaWebTool.run`) con `Solo modelli gratuiti` (PA-06): se il tentativo via provider viene negato (`AiError` o `ProviderAdmissionDenied` su `webSearch = true`), **NON** annullare la ricerca e **NON** mandare POST a pagamento — ripiegare pulitamente su `duckDuckGo(query)`.
3. **Flag DataStore una tantum (`PampaiSettingsStore.kt`):**
   - Aggiungere `composerActionsHintSeen: Boolean = false` in `PampaiSettings` (chiave DataStore `composer_actions_hint_seen`, assente = `false`) e `markComposerActionsHintSeen()`. Room resta **v15**.
4. **Prove unitarie `:core-assistant` (nomi `< 50` car.):**
   - `forceWebSearchAddsTurnContextLineOnly` (system prompt invariato byte per byte, riga presente in `buildTurnContext` prima di `MEMORY_HEADER`);
   - `forceWebSearchPreloadsWebTools` (con `forceWebSearch = true`, `cerca_web` è montato nel turno);
   - `autoWebSearchStillWorksWithoutPill` (con `forceWebSearch = false`, `cerca_web` resta disponibile automaticamente come prima);
   - `forceWebSearchFreeOnlyFallsBackToPublicWeb` (PA-06: 0 POST a pagamento verso OpenRouter, ripiego DuckDuckGo funzionante);
   - `composerActionsHintPersists` (`PampaiSettingsStore`).

### Tappa 2 · Dipendenze `engine-media`, `engine-editor`, `engine-scan` e Manifest

- `settings.gradle` ed `engine.properties` includono già `engine-media`, `engine-editor`, `engine-scan-core`, `engine-scan` (verificare `engine-doctor.ps1` OK).
- In `feature-assistant/build.gradle`: aggiungere `implementation project(":engine-media")`, `implementation project(":engine-editor")`, `implementation project(":engine-scan")`.
- In `app/src/main/AndroidManifest.xml`: aggiungere `<uses-permission android:name="android.permission.CAMERA" />` e `<uses-feature android:name="android.hardware.camera" android:required="false" />` (per lo scanner documenti `FluidScanDocumentContract`, chiesto solo al tocco). **Non** aggiungere `READ_MEDIA_IMAGES` se non strettamente necessario (Photo Picker + sorgenti remote `FluidMediaSources.discover` funzionano senza permessi foto invasivi; la striscia recenti in `FluidAttachmentPanel` gestisce da sé l'assenza del permesso).
- Configurare `FluidScanActivity.theme` con `PampaiTheme` all'avvio dell'app (`PampaiApplication` / `MainActivity`) così lo scanner eredita il tema di PampAI.

### Tappa 3 · Il campo `fluidAssistantField` in `FluidScreen(search = …)` + P-70 (`beforeTrailing`) + `FluidPasteButton`

- Migrare il composer della chat in `ChatRoute.kt` / `ChatComposer.kt` a **`FluidScreen(search = fluidAssistantField(...))`**:
  - **P-70 (`beforeTrailing`):** spostare `ContextRing` dentro `beforeTrailing = { contextForRing(state)?.let { ContextRing(...) } }` (area indipendente da 48 dp, subito prima del tasto finale; l'anello non invia mai la domanda e non perde la bozza!).
  - **Modello:** resta nella barra superiore (`ExactModelControl`), come fissato da § 3.4.
  - **Una riga a riposo e crescita:** il campo occupa 1 riga a riposo e cresce fino a `maxLines` sopra la tastiera, rispettando `topVeilWithIme` (P-77a) e `ChatJumpButton` posizionato pulitamente sopra il campo.
  - **Vassoio pillole (`pills`):**
    - `Aggiungi una chiave` / `Aria è spenta: accendila` (G6);
    - `Modifico il messaggio` (con X);
    - **Pillola C7 «Cerca sul web»** (accentata, con X per toglierla; sparisce all'invio; se inviata mentre Aria lavora viaggia in `QueuedQuestion`);
    - Plugin scelto (con X);
    - **`FluidPasteButton`** (`FluidPasteKind.Image` e `FluidPasteKind.Link`): compare da solo solo quando negli appunti c'è davvero un'immagine o un link (senza leggere gli appunti prima del tocco); toccandolo allega l'immagine o aggiunge il link alla bozza;
    - Chip allegati pendenti (vedi Tappa 4 per P-06 e P-07).
  - **Stati e interazioni da preservare senza regressioni:** bozza salvata (`ComposerState`), modifica e rinvia (`Edit`), invio e coda mentre Aria lavora (`Stop` / invio in coda), voce (`voiceLine` + permesso microfono PA-04 + `InitialSilence`), stop con guardia anti-doppio-tocco, `sentHold` (D-H), contrasto placeholder (G5), TalkBack pulito, scala 200%, RTL.
  - **Overlay di sistema:** lasciare `AssistantComposer(inlineField = false)` intatto per `PampaiSessionService`.

### Tappa 4 · Pannello allegati `engine-media`, fila C7 «Cosa vuoi fare», P-06 solo ritaglio, P-07 consegna animata, Scanner

1. **Pannello allegati `engine-media` (`FluidAttachmentPanelHost` + `FluidAttachmentPanel`):**
   - Avvolgere `FluidScreen` in `FluidAttachmentPanelHost` così il «+» apre il pannello al posto della tastiera (stessa altezza, senza salto) e toccando il campo la tastiera riprende il posto senza salto.
   - Integrare le sorgenti allegati:
     - **Foto / Galleria:** `FluidDeviceMediaSource` (o Photo Picker Android) + scoperta automatica delle sorgenti remote `FluidMediaSources.discover(context)` (così **MyCloud Gallery** compare automaticamente quando espone il contratto same-signature!);
     - **Fotocamera:** `AttachmentFiles.newCameraUri` + `TakePicture`;
     - **File:** `OpenMultipleDocuments` (`application/pdf`, `text/*`, `image/*`);
     - **Scanner documenti:** `FluidScanDocumentContract()` (`FluidScanRequest(output = FluidScanOutput.Pdf)` → allega il PDF scansionato).
   - **Fila «Cosa vuoi fare» (C7):** subito sotto gli allegati, con **«Cerca sul web»** (attiva la pillola nel campo e chiude il pannello) e predisposizione pulita per le future azioni (Grafico, Pagina, Immagine, Parla dal vivo). **Nessun «Pensa di più»** (DC-3).
   - **Suggerimento una tantum C7:** se `!composerActionsHintSeen`, mostra una sola volta un breve suggerimento discreto (es. al primo accesso alla chat / pannello) che presenta «Cosa vuoi fare», poi chiama `markComposerActionsHintSeen()`.
   - **Azioni conversazione conservate:** mantenere accessibili dal `+` (sotto «Cosa vuoi fare» o in sezione dedicata nel pannello) **Strumenti (plugin)**, **Nuova conversazione** e **Nuova chat temporanea**, senza perdere nulla di `.6b1`/`.6b2`.
2. **P-06 · Solo ritaglio (`rememberFluidImageCropperState` + `FluidImageEditor`):**
   - Toccando un allegato immagine nel vassoio del campo si apre `FluidImageEditor` in modalità **solo ritaglio** (`rememberFluidImageCropperState(FluidEditorSource.Uri(uri))`, `cropOnly = true`).
   - Confermando «Fine», esporta il ritaglio in un nuovo file cache (`AttachmentFiles`) senza toccare l'originale e sostituisce l'allegato pendente nella lista.
3. **P-07 · Consegna animata (`FluidDeliveryThumbnailEffect`):**
   - Gli allegati immagine in fase di lettura/preparazione/consegna mostrano nel vassoio del campo la miniatura con `FluidDeliveryThumbnailState` + `FluidDeliveryThumbnailEffect` (rispetta `LocalFluidMotionPolicy.current.reducedMotion`).

### Tappa 5 · C10 (il campo): `Confirm` all'invio e movimento campo → bolla

1. **Aptica `Confirm`:** in `ChatViewModel.send`, emettere `FluidHapticEvent.Confirm` quando una domanda viene accettata (invio diretto o messa in coda), verificabile in `FluidHapticTrace`.
2. **Movimento unico campo → bolla:** quando una domanda parte dal campo, animare l'ingresso della bolla utente appena comparsa con un singolo movimento fluido basato su `FluidMotion.standard()` (nessuna animazione / snap immediato quando `LocalFluidMotionPolicy.current.reducedMotion == true`).

---

## Verifiche finali obbligatorie prima di consegnare

1. **Suite completa 3 moduli `--rerun` con XML freschi** (svuota prima le 3 cartelle `D:/pampai-build/f12-6c/*/test-results/testDebugUnitTest`):
   - `:core-assistant:testDebugUnitTest --rerun`
   - `:feature-assistant:testDebugUnitTest --rerun`
   - `:app:testDebugUnitTest --rerun`
   - Obiettivo: **0 fallite, 0 errori, 0 saltate** su tutti e 3 i moduli (se `MemoryClassificationIntegrationTest` fa il flake FK noto, rilancia quella classe per confermare 0 fallimenti reali).
2. **Prove dedicate `.6c` (tutti i nomi `@Test < 50` car.):**
   - C7: pillola «Cerca sul web» arriva al `turnContext` (anche in coda), sparisce dopo invio, ricerca automatica intatta senza pillola, PA-06 `freeOnly` 0 POST a pagamento, suggerimento una tantum mostrato una volta sola, 0 «Pensa di più»;
   - P-70: `ContextRing` in `beforeTrailing` con bersaglio indipendente, non invia la domanda;
   - `FluidPasteButton`: incolla immagine/link solo quando presente negli appunti;
   - P-06: `rememberFluidImageCropperState` (`cropOnly = true`) esporta e aggiorna l'allegato senza toccare l'originale;
   - P-07: `FluidDeliveryThumbnailEffect` con e senza `reducedMotion`;
   - Pannello `engine-media`: foto/file/scanner + sorgente remota finta (tipo Gallery) + fila «Cosa vuoi fare»;
   - C10: `FluidHapticEvent.Confirm` registrato in `FluidHapticTrace` all'invio; movimento campo → bolla rispettoso di `reducedMotion`.
3. **Build, lint, dex e `engine-doctor`:**
   - `:app:assembleDebug :app:assembleProva :app:lintVitalProva :app:verificaMetodiDexDebug :app:verificaMetodiDexProva`
   - Verificare che **max PampAI** resti `< 20.000` (e totale `< 60.000`), e che CameraX/`engine-scan` non rompa `lintVitalProva` o R8!
   - `engine-doctor.ps1 -AppRoot D:\t3-worktrees\pampai\f12-6c` → `Tutto a posto.`
   - `git diff --check 1ee5fe46..HEAD` → pulito (exit 0), `engine/` pulito su `2f13ea06`, `core-assistant/schemas/` invariato (Room v15).
4. **Riepilogo finale:** elenca commit, conteggi XML freschi per modulo, numeri dex, e segnala chiaramente eventuali limiti o scelte di compromesso incontrate con `fluidAssistantField` / `FluidAttachmentPanel`.
