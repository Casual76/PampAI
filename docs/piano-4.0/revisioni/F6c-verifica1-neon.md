# Verbale di verifica 1 — PampAI `F12.pampai.6c · Il campo` ("Ibrido pulito")

- **Ruolo:** Revisore indipendente Giro 1 (Gemini 4 Neon)
- **Worktree:** `D:\t3-worktrees\pampai\f12-6c` (ramo `f12/6c-campo`)
- **Commit verificato:** `116e2c70a13f5fe54b7421f8507e03de34ebc85a` (delta `1ee5fe46..116e2c70`, 35 file, `+2382 / -480`, 8 commit: `c77bcf08`, `5a207a2d`, `4616193a`, `3742c3b9`, `80897704`, `a1276237`, `e3e4ce10`, `116e2c70`)
- **Submodule `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (R38, pulito)
- **Modalità verifica:** sola lettura su sorgenti, manifest, configurazione build, test e sorgenti dell'engine R38 · **Gradle NV · dispositivo NV**
- **Riferimenti:** `docs/piano-4.0/F6c-brief.md`, `docs/piano-4.0/F6c-report.md`, regole `fluid-engine` (`SKILL.md`)
- **Verdetto finale:** **`NON SI UNISCE`** (2 bloccanti · 7 da correggere · 6 note)

---

## 1. Controlli meccanici e invarianti

| Controllo | Esito | Evidenza sui sorgenti / git |
|---|---|---|
| `git rev-parse HEAD` | OK | `116e2c70a13f5fe54b7421f8507e03de34ebc85a` su ramo `f12/6c-campo` |
| `git status --short` (prima del verbale) | OK | Vuoto (worktree pulito) |
| `git diff --check 1ee5fe46..116e2c70` | OK | Exit `0`, nessun errore di whitespace o marcatore di conflitto |
| `engine/` fermo a R38 e pulito | OK | `git -C engine rev-parse HEAD` == `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`; `git -C engine status --short` vuoto |
| File protetti invariati | OK | Nessuna modifica in `core-assistant/schemas/` (Room resta **v15**), `docs/piano-4.0/piano.md`, `docs/piano-4.0/STATO.md`, `AssistantComposer.kt` (`inlineField = false` per l'overlay di sistema invariato), `SessionBar` / `SessionOverlay` |
| Permessi `app/src/main/AndroidManifest.xml` | OK | Aggiunti solo `android.permission.CAMERA`, `<uses-feature android:name="android.hardware.camera" android:required="false" />` e `<uses-feature android:name="android.hardware.camera.any" android:required="false" />` (righe 14–16). **Zero** `READ_MEDIA_IMAGES` o altri permessi non richiesti. `<queries>` per `dev.antigravity.fluidengine.media.SOURCE` arriva per manifest merge da `engine-media`; `FluidScanActivity` (`exported="false"`) e `FluidScanFileProvider` arrivano da `engine-scan` |
| Purezza di `:core-assistant` | OK | 0 import di Compose / `engine-ui` / `engine-media` / `engine-editor` / `engine-scan` in `core-assistant/src/` e `core-assistant/build.gradle`. `engine-media`, `engine-editor`, `engine-scan` abilitati in `engine.properties` / `settings.gradle` e aggiunti solo a `feature-assistant/build.gradle:69-71` |
| Nomi nuovi `@Test` < 50 caratteri | OK | Tutti i **37** nuovi `@Test` aggiunti in `1ee5fe46..116e2c70` sono < 50 caratteri (massimo: `forceWebSearchFreeOnlyFallsBackToPublicWeb`, 42 caratteri; 0 violazioni) |
| PA-03 (`strictToolExecution = true`) | OK | Preservato in entrambi i punti di `AssistantEngine.kt` (`askInput` riga 911, `estimateContext` riga 1727) |
| PA-06 (`freeOnly`, 0 POST a pagamento) | OK | `CercaWebTool` ripiega su DuckDuckGo su `AiError.RateLimited` di `FreeOnlyGuard` e su `ProviderAdmissionDenied`, senza richieste HTTP a pagamento |
| PA-18 (segreti / `local.properties` / keystore) | OK | Nessun segreto letto o presente nel diff |
| DC-3 (niente «Pensa di più» / «Pensa») e DC-4 (niente pollici) | OK | Zero pollici su/giù; in `ComposerActions.kt` e nella UI nessuna voce «Pensa di più» / «Pensa» (solo commenti e asserzioni negative nei test) |
| 7 gruppi di prove `.6b` ripristinate | OK | `FollowUpsUiTest.kt`, `ReadingWidthTest.kt`, `PlusSignInkTest.kt`, `StopGuardLookTest.kt`, `ContextRingUiTest.kt`, `ComposerUnderVeilTest.kt`, `PlusAfterRotationTest.kt` (più `ChatPageTest.kt`, `ChatTopVeilImeTest.kt`, `ChatRevealTest.kt`) verificati byte-identici rispetto a `1ee5fe46` |

---

## 2. Esito dell'audit per area

### 2.1 Nucleo (Tappa 1 · C7) — Solido
- **`ComposerActions.kt:13-48`:** `ComposerActionKind` è in `:core-assistant` (senza Compose); solo `WebSearch` ha `shipped = true`, le altre azioni (`.21a`, `.21b`, `.25`, `.26`) restano dietro `shipped = false` e fuori da `available`.
- **`PromptBuilder.kt:156-193`:** `buildSystem` è byte-identico; `FORCE_WEB_SEARCH_LINE` entra in `buildTurnContext` (riga 167) prima di `MEMORY_HEADER` (riga 179), mai nel testo utente salvato da `ConversationsRepository.startTurn` (mentre `strippedTurnContext` mantiene la riga della pillola nella storia di replay togliendo i ricordi).
- **`AssistantEngine.kt:809, 840-841, 1558-1559`:** `forceWebSearch` si propaga da `AssistantRequest` a `PromptContext` e `forcedWebGroups(...)` aggiunge `PampaiGroup.WEB` solo nel turno (e solo se presente nel registro, senza toccare `estimateContext` né mutare preventivamente `loadedGroups`). Vedi comunque **N2** su `QuickCommands`, `activateInitialGroups` e `startVoice`.
- **`WebTools.kt:124-139` (`CercaWebTool.run`):** gestisce correttamente `ProviderAdmissionDenied` (sottoclasse di `CancellationException` in engine R38, `ProviderAttemptLifecycle.kt:59`) chiamando `currentCoroutineContext().ensureActive()` a riga 136 così da rilanciare una cancellazione reale della coroutine ma ripiegare su `duckDuckGo(query)` su rifiuto di ammissione (`freeOnly` / tetto / selezione cambiata). Con `freeOnly = true` (PA-06), `FreeOnlyGuard` ferma `webSearch = true` prima del trasporto con `AiError.RateLimited` (0 POST a pagamento), intercettato a riga 128 verso DuckDuckGo.
- **`PampaiSettingsStore.kt:95, 139, 179, 200`:** `composerActionsHintSeen` di serie `false` (chiave `"composer_actions_hint_seen"`), `markComposerActionsHintSeen()` idempotente e thread-safe tramite DataStore `edit`.
- **`PampaiApplication.kt:46, 100` e `PampaiScanTheme.kt:16-21`:** `engineSettings` iniettato tramite `dagger.Lazy` (rispetta PA-22 e `DataStartupWiringTest`); `installPampaiScanTheme` registrato in `Application.onCreate()` prima di ogni apertura dello scanner, e `PampaiTheme` monta `FluidMotionPolicyProvider`.
- **`FluidPasteButton` (privacy appunti Android 12+):** verificato in `engine/engine-ui/.../FluidFieldClipboard.kt:208-226` che da API 31+ `rememberFluidPasteOffer` interroga solo `primaryClipDescription` / `getConfidenceScore` e non legge mai `primaryClip` prima del tocco (zero toast di sistema prima del tocco).

### 2.2 UI & "Ibrido pulito" (Tappe 2–5) — Bloccanti e difetti concreti
L'architettura scelta ("Ibrido pulito": `Composer` aria-minimale + `ChatPlusHost` / `FluidAttachmentPanelHost`) preserva bene la separazione degli overlay, la colonna di lettura e le 7 garanzie `.6b`, ma l'audit sui sorgenti ha evidenziato **2 bug bloccanti** (`CropDialog` che intrappola l'utente su «Annulla», e `PlusPanel` con doppio conteggio di `maxAttachments` + `onRemove` che non rimuove dal vassoio) e **7 difetti da correggere** (tasto Indietro su `+`, leak di `webSearchNext` su `openConversation`, `CancellationException` inghiottita in `mediaSources`, race/key/X inerte nelle consegne P-07, file temporanei non eliminati in `cache/ritagli/` e doppio tocco «Fine», `KEYBOARD_ITEM_KEY` che ignora `consumeWindowInsets`, `FieldRise` non disarmato su cancellazione preflight + buchi nelle prove).

---

## 3. Rilievi classificati

### BLOCCANTI

#### B1 — `CropDialog` (P-06) intrappola l'utente quando tenta di annullare un ritaglio modificato
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatComposer.kt:768-791` (`CropDialog`)
  - Interazione con `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:223, 367`
  - Engine R38: `engine/engine-editor/src/main/kotlin/dev/antigravity/fluidengine/editor/FluidImageEditor.kt:205-224, 285-292` e `engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidConfirmationDialog.kt:38-41`
- **Causa:** `CropDialog` monta `FluidImageEditor` dentro una `Dialog(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)` (una **finestra Android separata** sopra la finestra dell'Activity) senza ridefinire `LocalFluidGlassModalHostState`. Il `Dialog` eredita quindi il `modalHost` di `PampaiRoot` (`PampaiRoot.kt:223`), il cui `FluidGlassModalHost` (`PampaiRoot.kt:367`) è disegnato **nella finestra dell'Activity, completamente sotto il `Dialog` a schermo intero**.
- **Impatto reale:** appena l'utente muove o ruota il ritaglio (`state.hasChanges == true`) e tocca **«Annulla»** (o preme Indietro, se intercettato da `FluidImageEditor.kt:218`), `FluidImageEditor` imposta `confirmDiscard = true` (`FluidImageEditor.kt:206`). `FluidConfirmationDialog` vede `LocalFluidGlassModalHostState.current != null` (`FluidConfirmationDialog.kt:38-40`) e apre il dialogo di conferma «Scarta modifiche?» **nascosto dietro la finestra del `CropDialog`**, invisibile e irraggiungibile dal tocco. Un secondo tocco su «Annulla» non fa nulla perché `confirmDiscard` è già `true`. L'utente è bloccato nell'editor: può solo confermare il ritaglio indesiderato («Fine») o chiudere l'app.
- **Correzione richiesta:**
  1. Dentro il contenuto di `Dialog` in `CropDialog`, isolare il modal host: o montare un `FluidGlassModalHost` locale sopra `FluidImageEditor` (fornendo `LocalFluidGlassModalHostState provides localModalHost`, come già fa `FluidDocumentScanner.kt:272-273, 370`), oppure fornire `LocalFluidGlassModalHostState provides null` così che `FluidConfirmationDialog` ripieghi su `FluidAlertDialog` (finestra di dialogo sopra il `CropDialog`).
  2. Verificare anche che il tasto Indietro di sistema dentro `CropDialog` con modifiche pendenti non chiuda silenziosamente il `Dialog` tramite `onDismissRequest` bypassando la conferma (oppure delegare `onDismissRequest` alla stessa logica di annullamento).
  3. Aggiungere una prova UI in `CropOnlyTest` dentro `SessionModalRoot` (o con `FluidGlassModalHost` esterno come in `PampaiRoot`) che applica una modifica al ritaglio, tocca «Annulla», verifica che la conferma di scarto sia visibile e cliccabile sopra il cropper e che «Scarta» chiuda il dialogo senza modificare l'allegato.

#### B2 — `PlusPanel` ↔ `FluidAttachmentPanel`: doppio conteggio di `maxAttachments` e deselezione (`onRemove`) che non toglie l'allegato dal vassoio
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/PlusPanel.kt:113, 121-132`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatComposer.kt:390, 411`
  - Engine R38: `engine/engine-media/src/main/kotlin/dev/antigravity/fluidengine/media/FluidAttachmentPanel.kt:511, 536-542`
- **Causa (due difetti accoppiati nella stessa integrazione):**
  1. **Doppio conteggio del limite:** `PlusPanel` passa `attached = picked` e `maxAttachments = (MAX_STRIP - attached.size).coerceAtLeast(0)`, dove `attached` (`ChatComposer.kt:390`) è `state.attachments.map { it.name }`. Ogni foto scelta dalla striscia di Gallery incrementa `picked.size` (+1) **e** incrementa `state.attachments.size` (+1), che riduce `maxAttachments` (-1). Inside `FluidAttachmentPanel.kt:511`:
     `val atLimit = attached.size + pending.count { it !in attached } >= maxAttachments`.
     Con 0 allegati iniziali (`MAX_STRIP = 3`), dopo 2 foto `picked.size` è `2` e `maxAttachments` è `3 - 2 = 1`: `2 >= 1` → `atLimit = true`, **la 3ª foto della striscia viene bloccata**. Con 1 allegato già presente nel vassoio, basta 1 sola foto dalla striscia (`1 >= 3 - 2 = 1`) per bloccare la striscia a 2 allegati totali invece di 3.
  2. **Deselezione rotta e stato desincronizzato:** `PlusPanel.kt:126` implementa `onRemove = { key -> picked -= key }` **senza rimuovere l'allegato da `state.attachments`**. Quando l'utente tocca una foto già spuntata nella striscia (`FluidAttachmentPanel.kt:538-539`), la spunta sparisce dalla striscia facendo credere di averla tolta, ma la foto **resta allegata nel vassoio** (e toccandola di nuovo allega un duplicato). Inoltre, `picked` è uno stato locale `remember { mutableStateListOf<String>() }` che non si aggiorna se l'utente toglie la foto dalla X del vassoio o se chiude e riapre il `+`.
- **Correzione richiesta:**
  1. Collegare `picked` / `attached` in modo coerente agli allegati reali (associando la chiave media dell'item della striscia all'allegato inserito, oppure escludendo `picked.size` dal calcolo del limite residuo: gli allegati *fuori dalla striscia* sono `(attached.size - picked.size).coerceAtLeast(0)` e `maxAttachments = (MAX_STRIP - otherAttachments).coerceAtLeast(0)`).
  2. In `onRemove(key)`, rimuovere davvero l'allegato corrispondente dal vassoio (`onRemoveAttachment`) e riallineare `picked` quando un allegato viene tolto dalla X del vassoio.
  3. Aggiungere in `FieldC6cTest` una prova con sorgente Gallery finta che seleziona 3 foto aggiornando `state.attachments`, verifica che la 3ª foto sia allegabile, e verifica che il tocco di deselezione sulla striscia rimuova l'allegato anche dal vassoio.

---

### DA CORREGGERE

#### C1 — Il tasto Indietro di sistema non chiude il pannello del «+» quando è su `PlusPage.Main`
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/PlusPanel.kt:87-88`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatComposer.kt:336-426` (`ChatPlusHost`)
  - Engine R38: `engine/engine-media/src/main/kotlin/dev/antigravity/fluidengine/media/FluidAttachmentPanel.kt:265-342`
- **Causa:** il commento in `PlusPanel.kt:87` afferma *«Fuori dal pannello lo chiude l'host»* e registra `FluidBackHandler(enabled = page == PlusPage.Plugins)` solo per la sottopagina dei plugin. Tuttavia, `FluidAttachmentPanelHost` in `engine-media` **non registra alcun `BackHandler`/`FluidBackHandler`**, e neppure `ChatPlusHost` lo fa.
- **Impatto:** con il pannello del «+» aperto sulla pagina principale (`PlusPage.Main`), premere Indietro di sistema non chiude il pannello ma esce dalla chat / chiude l'app (oppure invoca `viewModel.backToBranch()` a `ChatRoute.kt:294`), violando la regola del design system (`menu → pannello → selezione → pagina`).
- **Correzione richiesta:** aggiungere `FluidBackHandler(enabled = panel.isOpen) { panel.close() }` in `ChatPlusHost` (prima del `FluidBackHandler` interno di `PlusPanel` così che in `PlusPage.Plugins` il gestore più interno abbia precedenza e torni a `PlusPage.Main`), e aggiungere una prova con `back()` su `PlusPage.Main` in `ComposerPopoverTest`.

#### C2 — La pillola «Cerca sul web» (`webSearchNext`) non si azzera al cambio chat (`ChatViewModel.openConversation`)
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt:1570-1649` (`clearComposer`, `newConversation`, `openConversation`)
- **Causa:** `newConversation()` azzera `webSearchNext.value = false` (riga 1599), mentre `openConversation()` (righe 1639–1646) chiama `clearComposer()` senza azzerare `webSearchNext` (né `deepNext`).
- **Impatto:** attivando «Cerca sul web» nella chat A e aprendo la chat B (dal cassetto/cronologia, da «Riprendi l'ultima chat», da una notifica, da un ramo o da `acceptHandoff` verso una chat esistente), la pillola resta accesa nella chat B e forza la ricerca web sulla domanda successiva di una conversazione diversa. (Si noti anche l'ordine `clearComposer()` → `releaseQueue()` a righe 1640–1641: se si sposta il reset in `clearComposer()`, una domanda in coda di chat A rilasciata nel campo di chat B riaccenderebbe comunque `webSearchNext`; va deciso coerentemente rispetto alla semantica di `releaseQueue()` o azzerato dopo `clearComposer()` / in `openConversation` quando non si rilascia una coda.)
- **Correzione richiesta:** azzerare `webSearchNext.value = false` (e `deepNext.value = false`) anche in `openConversation` quando `conversationId != previousId`, e coprire il caso con una prova in `WebPillVmTest` (`open(otherId)` e `newConversation()`).

#### C3 — `ChatPlusHost` inghiotte `CancellationException` nella scoperta delle sorgenti media, disabilitando per sempre Gallery
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatComposer.kt:377-380`
- **Causa:**
  ```kotlin
  var remote by remember { mutableStateOf<List<FluidMediaSource>?>(null) }
  LaunchedEffect(panel.isOpen) {
    if (panel.isOpen && remote == null) remote = runCatching { mediaSources(context) }.getOrDefault(emptyList())
  }
  ```
  Se l'utente apre il «+» e lo richiude prima che `FluidMediaSources.discover(context)` completi (fino a 3 s di timeout), il `LaunchedEffect(panel.isOpen)` viene cancellato; `runCatching` cattura la `CancellationException` e assegna `remote = emptyList()`. Da quel momento `remote == null` è falso per tutto il resto della vita dello schermo, quindi la striscia di Gallery non viene mai più cercata.
- **Correzione richiesta:** sostituire `runCatching` con `try { remote = mediaSources(context) } catch (e: CancellationException) { throw e } catch (_: Exception) { remote = emptyList() }`.

#### C4 — Consegne P-07 (`attachNow` e `ChatPlus.deliveries`): race su cambio chat, `key(delivery)` mancante e X inerte su `DeliveryTile`
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt:1918-1927` (`attachNow`)
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatComposer.kt:301-309, 354, 620, 724-727`
- **Dettagli:**
  1. **Race su cambio chat in `attachNow`:** `ChatViewModel.attachNow(uri)` sospende su `withContext(Dispatchers.IO) { load(uri) }` (riga 1923) senza catturare e ricontrollare `composerEpoch.value` (né `activeConversationId.value`). Una foto pesante o remota avviata nella chat A può completare dopo il passaggio a chat B o «Nuova conversazione» e allegarsi silenziosamente alla chat B.
  2. **Miniature orfane su cambio chat e `CancellationException`:** `ChatPlusHost` a riga 354 chiude `panel` sul cambio di `chatKey`, ma non svuota/annulla `plus.deliveries` (una foto in volo di chat A resta visibile come `DeliveryTile` nel vassoio di chat B). Inoltre a riga 305 `runCatching { attachNow.value(uri) }` cattura `CancellationException`.
  3. **`key(delivery)` mancante (`ChatComposer.kt:620`):** `plus.deliveries.forEach { delivery -> DeliveryTile(delivery) { plus.deliveries -= delivery } }` senza `key(delivery)`. Quando sono in volo 2 foto e la prima termina, la seconda slitta nello slot composizionale 0, facendo resettare `remember(delivery)` (`photo = null`) e rilanciare il decode da disco.
  4. **Pulsante X inerte e annunciato da TalkBack (`ChatComposer.kt:724-727`):** `DeliveryTile` passa `onRemove = {}` a `FluidComposerAttachment`, che disegna il tasto X (48 dp) con semantica cliccabile (`"Togli Foto in arrivo"`), ma toccarlo non annulla né rimuove nulla.
- **Correzione richiesta:** verificare `composerEpoch` in `attachNow`; cancellare/svuotare `deliveries` su cambio `chatKey` (e non mangiare `CancellationException` in `ChatPlus.attach`); avvolgere `DeliveryTile` in `key(delivery)`; rendere la X realmente annullabile (cancellando il `Job` di quella consegna e scartando l'allegato) o non mostrare una X finta se non annullabile.

#### C5 — File temporanei in `cache/ritagli/` (e `cameraUri` annullata) mai eliminati a fine uso + doppio tocco su «Fine» in `CropDialog`
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatComposer.kt:362-370, 768-801`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AttachmentFiles.kt:17-42`
- **Dettagli:**
  1. **Persistenza non necessaria su disco (anche per chat temporanee):** `CropDialog` scrive `originale-*.jpg` in `cache/ritagli/` (`ChatComposer.kt:771`) e `exportCrop` scrive `ritaglio-*.jpg` e ne rilegge i byte in memoria (`ChatComposer.kt:797-800`), ma **nessuno dei due file viene eliminato al termine o alla chiusura del dialogo**. Restano in cache potenzialmente per giorni (la pulizia `> 1h` in `AttachmentFiles.kt:40` gira solo se e quando viene aperto un altro ritaglio), anche dopo aver lasciato una chat temporanea. Analogamente, se la fotocamera viene annullata (`saved == false` a `ChatComposer.kt:365`), il file `cameraUri` non viene eliminato, e se `cameraLauncher.launch(it)` fallisce (es. dispositivo senza app fotocamera, dato `camera required="false"`), `cameraUri` non viene azzerato né viene mostrato un avviso.
  2. **Doppio tocco «Fine» ed errore silenzioso (`ChatComposer.kt:782-787`):** `onDone` lancia una coroutine su `scope` senza guardia `exporting`, permettendo due `exportCrop` concorrenti e doppia invocazione di `onCropped`; in caso di errore di export (bitmap corrotta/OOM/IO) chiude silenziosamente senza avviso (`actions.onNotice(...)`).
- **Correzione richiesta:** eliminare `source` in `DisposableEffect(source) { onDispose { source.delete() } }` (dopo lo smontaggio del cropper) ed eliminare `target` in un blocco `finally` dentro `exportCrop`; ripulire `cameraUri` su `saved == false` / errore `launch` con avviso utente; aggiungere una guardia `exporting` su `onDone` e notificare l'errore di ritaglio all'utente.

#### C6 — `KEYBOARD_ITEM_KEY` usa `windowInsetsBottomHeight`, che ignora `consumeWindowInsets`: doppio spazio in fondo alla lista nella transizione tastiera → «+»
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt:754-760` (e affermazione imprecisa in `F6c-report.md:95-96`)
- **Causa:** il commento a `ChatRoute.kt:756-757` assume che *«col pannello del "+" aperto l'host ha consumato la tastiera, e l'item resta a zero»*, ma l'implementazione usa:
  ```kotlin
  Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime.exclude(WindowInsets.navigationBars)))
  ```
  In Compose Foundation (`WindowInsetsSize.kt`), `Modifier.windowInsetsBottomHeight(insets)` legge **direttamente** il valore lordo di `insets` e **non sottrae `ModifierLocalConsumedWindowInsets`** (a differenza di `Modifier.windowInsetsPadding(...)` / `imePadding()`). Di conseguenza, quando `FluidAttachmentPanelHost` apre il pannello del «+» da tastiera aperta (o con tastiera in chiusura animata) e accorcia subito il viewport di `FluidScreen` dell'altezza del pannello consumando l'inset, `KEYBOARD_ITEM_KEY` continua a sommare l'intera altezza di `ime - navigationBars` in fondo alla `LazyColumn`, creando un doppio vuoto e uno scatto della lista.
- **Correzione richiesta:** sostituire `windowInsetsBottomHeight(...)` con un modificatore che rispetti gli inset già consumati (es. `Modifier.windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))`, che opera comunque in fase di misura senza ricomposizioni della `LazyColumn`).

#### C7 — `FieldRise` resta armato se il preflight viene annullato + buchi di copertura nelle prove `.6c`
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt:445-459`
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/CropOnlyTest.kt`
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/ComposerPopoverTest.kt`
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/WebPillVmTest.kt`
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/FieldC6cTest.kt`
- **Dettagli:**
  1. **Annullamento del preflight (`ChatRoute.kt:445-459`):** `rise.arm(...)` viene chiamato prima di `viewModel.send(...)` / `editAndResend(...)`, e `rise.disarm()` è chiamato solo in `.also { accepted -> if (!accepted) rise.disarm() }` (riga 459). Se l'utente tocca Stop durante `"Preparo la richiesta…"` (`preparation?.cancel()`), `viewModel.send` rilancia `CancellationException` (`ChatViewModel.kt:1138`), saltando `.also` e lasciando `rise.armed == true`; il primo messaggio nuovo successivo (es. da voce o da suggerimento) animerà indebitamente. Usare `try { ... } catch (e: CancellationException) { rise.disarm(); throw e }`.
  2. **Lacune di copertura nei test che hanno lasciato passare B1, B2, C1, C2:**
     - `CropOnlyTest.kt`: non monta `CropDialog` dentro `SessionModalRoot` (non ha intercettato B1), esporta senza aver applicato alcun ritaglio/rotazione (identità) e non inserisce tag EXIF/GPS nel JPEG sorgente per verificare davvero l'assenza di metadati GPS nell'output (il codice di produzione passa `keepLocation = false` e `shrinkImage` ricodifica, quindi la privacy EXIF/GPS è rispettata, ma la prova non la discrimina).
     - `ComposerPopoverTest.kt`: non verifica `back()` su `PlusPage.Main` (non ha intercettato C1).
     - `WebPillVmTest.kt`: non testa `open(otherId)` (C2), `newConversation()` né `editAndResend` (controllo di `Confirm` + spegnimento pillola).
     - `FieldC6cTest.kt`: non testa la selezione di 3 foto + deselezione dalla striscia Gallery finta (B2); `pasteImageAttachesWithDelivery` usa una `attach` sincrona che termina istantaneamente, senza verificare la comparsa e il completamento del `DELIVERY_TAG`.

---

### NOTE (osservazioni minori e verifiche per il collaudo sul Tab S9 vivo)

- **N1 — Conferma della segnalazione § 6.1 su `engine-media` (fuori perimetro `.6c`):** confermato sui sorgenti di `engine/engine-media/src/main/kotlin/dev/antigravity/fluidengine/media/FluidAttachmentPanel.kt:284-285` che `snapshotFlow` sopprime le emissioni consecutive uguali, rendendo morto il ramo `if (now > 0 && now == previous) state.keyboardPx = now`. Di conseguenza `keyboardPx` resta `0` e il pannello si apre a `defaultPx = 300.dp + nav` (o `max(defaultPx, imeNow)`), causando un salto verso l'alto in orizzontale dove la tastiera è più bassa di `300.dp + nav`. Da confermare sul Tab S9 vivo e aprire nel thread dell'engine.
- **N2 — Micro-comportamenti C7 in `AssistantEngine` e `ChatViewModel`:**
  - `AssistantEngine.kt:448`: con la pillola «Cerca sul web» accesa, `QuickCommands` può ancora intercettare frasi come *«che giorno è oggi»* o *«apri wikipedia»* prima del modello (valutare se saltare `QuickCommands` quando `request.forceWebSearch` è vero).
  - `AssistantEngine.kt:840-841, 952` + `AiOrchestrator.kt:1138`: `AssistantEngine` non muta `loadedGroups` prima del turno, ma `AiOrchestrator.activateInitialGroups` inserisce `PampaiGroup.WEB` in `conversation.loadedGroups` durante il turno (comportamento standard del catalogo gerarchico; nel turno successivo comunque non compare `FORCE_WEB_SEARCH_LINE`). Senza app federate (`!skipRouter`), `preselectedGroups` non vuoto salta il router Stage 1 per quel turno come per un plugin.
  - `ChatViewModel.kt:1241-1263`: `startVoice` non propaga `webSearchNext` a `runtime.startListening` né spegne la pillola se l'utente attiva «Cerca sul web» e poi tocca il microfono.
- **N3 — `PlusPanel.kt:104, 141`:** `val sources = remember(remote) { ... }` ha chiave `remote` ma non usa `remote` (usare `rememberUpdatedState` sulle callback); toccare «Cerca sul web» nel pannello quando è già spuntata chiama `onAction(WebSearch)` → `actions.onWebSearch(true)` anziché spegnerla (valutare toggle `!model.webSearch`).
- **N4 — `FluidPasteButton` (`ChatComposer.kt:572-575, 614-619`):** `rememberFluidPasteOffer` è chiamato due volte per ciascun tipo (una volta in `Composer` per `hasPills`, una seconda volta dentro `FluidPasteButton`), duplicando i listener sugli appunti/lifecycle con un fotogramma iniziale di stato `available = false`; inoltre `FluidPasteButton` usa il backdrop di default `LocalFluidCanvasBackdrop` (`backdrops.canvas`) anziché lo stack della pagina. La privacy Android 12+ (zero `primaryClip` prima del tocco) è confermata intatta.
- **N5 — Micro-dettagli UI / accessibilità / stato:**
  - `AttachmentTile` (`ChatComposer.kt:747`): duplica `contentDescription = attachment.name.take(40)` sul `Box` esterno oltre a quello interno di `FluidComposerAttachment.kt:297`, e non suggerisce l'azione di apertura del ritaglio (es. `onClickLabel = "Ritaglia"`).
  - `ContextRing` ↔ `+`: con pointer touch `ComposerPopover` (`FluidPresentationMode.Parallel`) si chiude al tocco fuori, ma via TalkBack/tastiera `ContextRing` aperto + attivazione del `+` non chiude esplicitamente il popover del contesto.
  - `CropDialog`: `cropping` usa `remember` (non `rememberSaveable`), quindi una rotazione dello schermo chiude il ritaglio perdendo il lavoro; `AttachmentFiles.cropSource` scrive su disco in modo sincrono sul main thread dentro `remember`.
  - `FieldRise` su nuova chat (`ChatRoute.kt:723-739`): `LiveBubble` consuma `claimLive()`, ma appena Room inserisce la domanda (20–50 ms) `LiveBubble` viene sostituita da `UserBubble` (`rising = false`), interrompendo a metà la salita di `56.dp`. Verificare l'effetto visivo sul Tab S9 vivo.
- **N6 — Collaudo vivo sul Tab S9 e APK `prova` firmato:** questa verifica è **Gradle NV · dispositivo NV**. Prima della chiusura finale restano obbligatori: (a) compilazione e suite di test locali con Gradle, (b) assemblaggio dell'APK `prova` sul PC locale con la chiave reale (il report § 4.3 segnala il ripiego alla chiave di debug in Cloud VM), (c) collaudo sul Tab S9 vivo di tutti i punti § 7–8 del report (pannello `+` / tastiera § 6.1, scanner con `PampaiScanTheme`, MyCloud Gallery reale `SameSignature`, incolla link/immagine su Android 12+ senza toast di sistema, TalkBack al 200% e in RTL, animazione `FieldRise` + aptica `Confirm`).

---

## 4. Verdetto finale e criteri per Giro 2

**Verdetto: `NON SI UNISCE`** (**Gradle NV · dispositivo NV**).

Per passare a `SI UNISCE` nel Giro 2 occorre risolvere:
1. I **2 bloccanti**: **B1** (modal host isolato in `CropDialog` + test di scarto dentro `SessionModalRoot`) e **B2** (conteggio `maxAttachments` e sincronizzazione `onRemove` tra `PlusPanel` e `state.attachments` + test 3 foto e deselezione).
2. I **7 punti da correggere**: **C1** (`FluidBackHandler` su `PlusPage.Main`), **C2** (reset `webSearchNext` in `openConversation`), **C3** (non inghiottire `CancellationException` in `mediaSources`), **C4** (`composerEpoch` in `attachNow`, cleanup `deliveries` su cambio chat, `key(delivery)` e gestione X su `DeliveryTile`), **C5** (cleanup immediato `source`/`target` in `cache/ritagli/` e `cameraUri` annullata + guardia doppio tocco «Fine»), **C6** (`KEYBOARD_ITEM_KEY` con rispetto di `consumeWindowInsets`), **C7** (disarmo `FieldRise` su `CancellationException` + estensione delle 4 prove discriminanti).
