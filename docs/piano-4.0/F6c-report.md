# Report · F12.pampai.6c — Il campo («ibrido pulito»)

- **Ramo:** `f12/6c-campo`. Le cinque tappe sono state fatte nel worktree `D:\t3-worktrees\pampai\f12-6c` (base `c77bcf08` =
  `main@1ee5fe46` + il brief); la rifinitura «ibrido pulito» sulla Cloud VM (`/home/builder/PampAI`, build
  `/home/builder/pampai-build/f12-6c`), sopra `a1276237`. Spinto solo `f12/6c-campo`; `main` non toccato.
- **Engine:** R38 `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`, non toccato (`git -C engine status --short` vuoto).
- **In breve:** scelta di Alessio del 14/12, **«ibrido pulito»**: restano **tutte** le novita' della .6c (C7 nel nucleo e
  nel pannello, le dipendenze e il manifest, il pannello del «+» di `engine-media`, P-06, P-07, il tasto incolla, il
  suggerimento della prima volta, C10), ma la chat torna al **composer aria-minimale** (`Composer` su
  `AssistantComposer(inlineField = true)` / `ChatInputRow`) nell'`overlay` di `FluidScreen`, con la pagina avvolta da
  `FluidAttachmentPanelHost`. Il campo dell'engine (`fluidAssistantField`) e' rinviato finche' l'engine non chiude le quattro
  richieste gia' mandate (§ 5). Tornano tutte le garanzie della .6b1/.6b2/.6b3. Room resta alla v15. Nessun dispositivo usato.

## 1. I commit

| Commit | Tappa | Cosa copre |
|---|---|---|
| `5a207a2d` | 1 · C7 nel nucleo | `ComposerActionKind`, `forceWebSearch` (`AssistantRequest`, `PromptContext`), la riga nel contesto in coda, il gruppo del web nel primo giro, il ripiego di `cerca_web` su `ProviderAdmissionDenied`, `composer_actions_hint_seen` |
| `4616193a` | 2 · Dipendenze e manifest | `engine-media`, `engine-editor`, `engine-scan` in `:feature-assistant`; `CAMERA` e la fotocamera facoltativa; `FluidScanActivity.theme` col tema di PampAI |
| `3742c3b9` | 3 + 4 · Il campo e il pannello | (il campo dell'engine, poi sostituito) `PlusPanel` (`FluidAttachmentPanelHost`/`FluidAttachmentPanel`, fonti, Gallery, scanner, «Cosa vuoi fare», conversazione), P-06, P-07, `FluidPasteButton`, il suggerimento della prima volta, `ChatViewModel` |
| `80897704` | 5 · C10 del campo | `Confirm` in `send`/`editAndResend`, `FieldRise` (la bolla che sale con `FluidMotion.standard()`), prove |
| `a1276237` | report | la prima versione di questo report |
| `e3e4ce10` | «ibrido pulito» | il composer aria-minimale con le novita' della .6c innestate, `ChatPlus`/`ChatPlusHost`, le prove della .6b ripristinate e quelle del pannello sulla pagina vera; via `ComposerShim.kt` |
| `116e2c70` | report | `docs/piano-4.0/F6c-report.md` aggiornato per «ibrido pulito» |
| (questo) | correzioni giro 1 | chiusi B1 (`CropDialog` con `FluidGlassModalHost` locale), B2 (conteggio `maxAttachments` e deselezione sincronizzata di Gallery), C1–C7 (`FluidBackHandler` su `+`, reset `webSearchNext` su `openConversation`, `CancellationException` in `mediaSources`, `composerEpoch`/`key`/X annullabile su P-07, pulizia file cache/camera + guardia «Fine», `KEYBOARD_ITEM_KEY` con `windowInsetsPadding`, `FieldRise` su cancellazione preflight) + 6 nuove prove mirate |

## 2. I file

**`core-assistant`** (`C/` = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`), invariati dalla tappa 1:
- `C/chat/ComposerActions.kt` (nuovo) — `ComposerActionKind`: `WebSearch` acceso; `Chart` (.21a), `Page` (.21b), `Image`
  (.25), `LiveVoice` (.26) col loro posto e `shipped = false`, quindi non compaiono. Nessun «Pensa di più».
- `C/prompt/PromptBuilder.kt` — `PromptContext.forceWebSearch`, `FORCE_WEB_SEARCH_LINE`, la riga in `buildTurnContext` prima
  dei ricordi. `buildSystem` non cambia.
- `C/runtime/AssistantRuntime.kt` — `AssistantRequest.forceWebSearch`.
- `C/runtime/AssistantEngine.kt` — `forceWebSearch` nel `PromptContext` della domanda; `forcedWebGroups(…)` aggiunge
  `PampaiGroup.WEB` ai gruppi fissi del primo giro (come un plugin). L'anello (`estimateContext`) non cambia.
- `C/tools/web/WebTools.kt` — `CercaWebTool`: un `ProviderAdmissionDenied` ora ripiega su DuckDuckGo; un annullamento vero
  passa (`ensureActive`).
- `C/settings/PampaiSettingsStore.kt` — `composerActionsHintSeen`, `markComposerActionsHintSeen()`, chiave
  `composer_actions_hint_seen` (assente = non visto).

**`feature-assistant`** (`F/` = `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`):
- `F/chat/ChatComposer.kt` — **la base aria-minimale di `4616193a`** (`ComposerState` col testo in uno stato semplice,
  `Composer` su `AssistantComposer(inlineField = true)`, il «+» di vetro separato col ripiego D-A, l'anello nello slot
  `chips`, `fieldLinesBelowVeil`, `rememberOpenWithRoom`, `ChatSwitch`) con innestati: `ComposerModel.webSearch`/
  `actionsHintSeen`, le azioni nuove di `ComposerActions`, `ComposerState.appendLink`, **`ChatPlus`** (lo stato del
  pannello, le consegne P-07, `attach`, `panelFocus`) e **`ChatPlusHost`** (`FluidAttachmentPanelHost` + `PlusPanel` con le
  fonti, i launcher e la scoperta delle sorgenti), il vassoio nuovo, `DeliveryTile`, `AttachmentTile`, `CropDialog`,
  `exportCrop`. Tolti `ChatField`, `ChatFieldMetrics`, `readVeil`, il menu di vetro del «+» (`ComposerPopover` resta per
  l'anello).
- `F/chat/PlusPanel.kt` — come nella .6c, piu' `firstFocus` (il primo posto per Tab).
- `F/chat/ChatRoute.kt` — torna l'`overlay` aria-minimale (pillola ↓ e composer con `navigationBarsPadding`,
  `imePadding`, `fluidReadingWidth(ChatReadingWidth)`, `ariaBottomClearance`, la misura per la lista e per `ChatReveal`),
  l'item della tastiera in fondo alla lista; restano la pillola C7 e il suggerimento dal `ChatViewModel`, le azioni nuove,
  `FieldRise` sulle bolle. Nuovi: `rememberChatPlus`, `ChatPlusHost` attorno alla pagina, `panelOverNavigation` (§ 3.2).
- `F/chat/ChatFieldRise.kt`, `F/chat/ChatViewModel.kt`, `F/chat/SendAdmission.kt`, `F/chat/AttachmentFiles.kt`,
  `F/theme/PampaiScanTheme.kt`, `feature-assistant/build.gradle` — come nella .6c.

**`app`:** `AndroidManifest.xml` (`CAMERA`, `android.hardware.camera` e `camera.any` facoltative), `PampaiApplication.kt`
(`installPampaiScanTheme`) — come nella .6c.

**Non toccati:** `engine/`, `core-assistant/schemas/` (**Room v15**), `piano.md`, `STATO.md`, `AssistantComposer.kt`
(l'overlay di sistema resta su `AssistantComposer(inlineField = false)`; la chat usa di nuovo il ramo in linea),
`SessionBar`/`SessionOverlay`. I due `AskInput` di `AssistantEngine` hanno ancora `strictToolExecution = true` (PA-03,
riprovato in `ForceWebSearchTest`).

## 3. Le scelte

### 3.1 C7 — «Cerca sul web» (invariata)
- La pillola vive nel `ChatViewModel` (`webSearchNext`): si accende dalla fila «Cosa vuoi fare», si toglie con la X, parte
  con la domanda (`AssistantRequest.forceWebSearch`) e si spegne all'invio. In coda viaggia in `QueuedQuestion`; tolta dalla
  coda torna nel campo; una chat nuova la spegne.
- Nel nucleo solo una riga in coda: `Richiesta dell'utente: cerca sul web prima di rispondere (usa cerca_web per dati
  aggiornati e cita le fonti).` Il prompt di sistema non cambia.
- Il gruppo del web entra fra i gruppi fissi del primo giro come quello di un plugin.
- PA-06: con «Solo modelli gratuiti» la guardia ferma il plugin web di OpenRouter prima dell'invio (0 POST) e `cerca_web`
  ripiega sul motore pubblico; ora anche su `ProviderAdmissionDenied`.
- Il suggerimento della prima volta e' una pillola discreta nel vassoio («Novità: nel + trovi «Cosa vuoi fare»»), segnata
  come vista appena compare; se ne va aprendo il «+», con la sua X o con l'invio.

### 3.2 Il composer «ibrido pulito»
- **La pagina:** `ChatPlusHost(plus, …) { Box { fondale; FluidScreen(search = null, overlay = { pillola ↓; Box(…) { Composer } }) } }`.
  `ChatPlusHost` e' `FluidAttachmentPanelHost(state = plus.panel, panel = { PlusPanel(…) })`; `ChatPlus` (creato con
  `rememberChatPlus` nella `ChatRoute`) e' cio' che composer e pannello condividono: lo stato del pannello, le foto in arrivo
  (P-07) e `attach` con l'esito.
- **Il «+»:** il tasto di vetro separato di aria-minimale, col ripiego D-A (il segno disegnato sopra il vetro con
  l'inchiostro `glassInk` che il vetro da' al suo contenuto, il nome sul tasto che si tocca). Il tocco fa
  `panel.toggle()`: il pannello sale **al posto della tastiera** (alla sua altezza), il segno ruota a 45° e TalkBack dice
  `PLUS_CLOSE_LABEL` («Chiudi il menu Allega o scegli»). Al cambio di chat (`ChatSwitch`, stessa regola della .6b1) l'host
  chiude il pannello; l'invio lo chiude; Tab dal «+» aperto entra nel pannello (`onPreviewKeyEvent` →
  `panelFocus.requestFocus(Enter)`: con `focusProperties { next = … }` Compose cerca «avanti» dentro un gruppo e fallisce).
- **Un pannello alla volta:** l'anello che apre il contesto chiude il pannello del «+» (giro 3, punto 5).
- **Gli inset:** `FluidAttachmentPanelHost` misura la pagina alta quanto resta sopra il pannello e ne consuma gli inset in
  fondo (`consumeWindowInsets` di quanto riserva). Il composer e la pillola ↓ li rispettano gia' (`navigationBarsPadding`,
  `imePadding`, `ariaBottomClearance` scendono a zero): il composer si posa **8 dp sopra il pannello** (il suo margine,
  come sopra la tastiera) e la pillola ↓ resta alla stessa distanza dal composer. L'item della tastiera
  (`windowInsetsPadding(ime − barra, Bottom)`) rispetta gli inset consumati e scende anch'esso a zero. L'unica cosa che contava due volte era il margine della
  lista: `FluidScreenDefaults.bottomContentPadding` somma la barra di sistema senza guardare cosa e' consumato. La
  `ChatRoute` legge gli inset consumati (`onConsumedWindowInsetsChanged`) e toglie da `extraBottomPadding` la parte della
  barra coperta dal pannello (`panelOverNavigation`, in un `derivedStateOf`: la molla ricompone la pagina solo nei pochi
  fotogrammi in cui passa sopra la barra). Con la tastiera su, aprire il pannello e far scendere la tastiera non sposta il
  composer.
- **Il vassoio** (`pills`, il `FlowRow` di `AssistantComposer`): «Aggiungi una chiave» / «Aria è spenta: accendila» (G6),
  «Modifico il messaggio» (X), **«Cerca sul web»** (accentata, X), **il suggerimento della prima volta**, il plugin (X),
  **`FluidPasteButton`** per `Image` e `Link` (solo se `rememberFluidPasteOffer(kind).available`, che non legge il
  contenuto), **`DeliveryTile`** (P-07) e **`AttachmentTile`** (la foto si tocca per il solo ritaglio, P-06; la X la toglie).
  «Preparo la richiesta…» resta quella di `AssistantComposer`.
- **L'anello** torna nello slot `chips` di `ChatInputRow`, subito prima di Invio/microfono: bersaglio suo, non invia.
- Tornano dal composer di prima: il microfono che TalkBack chiama **«Parla»** (`AriaChatStrings.voiceStart`), **«Invia in
  coda»** accanto allo Stop (`StopAndQueue`), il disco di Invio da 34 dp nel bersaglio da 48, la tinta della barra quando
  c'e' qualcosa da inviare, lo Stop piu' chiaro mentre ignora i tocchi (`STOP_WAITING_ALPHA`), il vetro che si allunga fino
  al microfono, la colonna di lettura da 600 dp anche per il composer, la tenuta `SENT_HOLD_MS` (D-H) e il permesso del
  microfono chiesto da `AssistantComposer` (PA-04).

### 3.3 Il pannello (invariato dalla tappa 4)
- «Allegati» con `FluidAttachmentPanel`: la striscia della prima sorgente di un'altra app scoperta con
  `FluidMediaSources.discover` (cercata la prima volta che si apre il «+»), poi Fotocamera (permesso al tocco, col suo «no»),
  Foto (Photo Picker), File, «Scansiona un documento» (`FluidScanDocumentContract`, `FluidScanOutput.Pdf`). Sotto «Cosa vuoi
  fare» (solo «Cerca sul web») e «Conversazione» (Strumenti con la sua pagina e Indietro, Nuova conversazione, Nuova chat
  temporanea). Il pannello scorre tutto insieme.
- P-06: `FluidImageEditor` con `rememberFluidImageCropperState` (solo ritaglio) in un dialogo a tutto schermo; «Fine»
  esporta in `cache/ritagli/ritaglio-….jpg` e `replaceAttachment` mette il ritaglio al posto dell'allegato.
- P-07: una foto che arriva (Photo Picker, fotocamera, incolla, Gallery) ha la sua miniatura con
  `FluidDeliveryThumbnailEffect`; l'esito arriva da `ChatViewModel.attachNow`.

### 3.4 C10 (invariata)
- `Confirm` dal `ChatViewModel` quando la domanda parte o va in coda (anche «Modifica e rinvia»).
- La domanda che parte dal composer arma `FieldRise`; la sua bolla sale di 56 dp con `FluidMotion.standard()`; «Riduci
  movimento»: subito al suo posto.

## 4. Le prove

**Suite completa, XML freschi** (le tre cartelle svuotate prima; `--rerun` dopo ogni task; Cloud VM):

| Modulo | XML | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| `core-assistant` | 149 | 1.163 | 0 | 0 | 0 |
| `feature-assistant` | 101 | 691 | 0 | 0 | 0 |
| `app` | 18 | 138 | 0 | 0 | 0 |

Un giro solo dei tre moduli insieme (`--continue`, `--max-workers=2`, nessun rilancio): `MemoryClassificationIntegrationTest`
non ha fatto il suo flake FK e `UiCorrectionsTest` e' passata intera. Rispetto alla prima versione del report,
`feature-assistant` ha un XML in piu' (`PlusSignInkTest`, ripristinato; `ComposerShim.kt` non era una classe di prove) e 9
prove in piu'.

### 4.1 Le garanzie ripristinate (identiche a `main`/`4616193a`)
1. `FollowUpsUiTest`: **0 ricomposizioni** degli item della lista mentre si scrive nel composer (§ 9.8.6 della .6b3).
2. `ReadingWidthTest`: sul tablet la lista **e il composer** nella colonna di `ChatReadingWidth` (600 dp).
3. `PlusSignInkTest`: il segno del «+» con l'inchiostro del suo vetro (integrale).
4. `StopGuardLookTest`: lo Stop «in attesa» (`STOP_WAITING_ALPHA` / `StopWaiting`) e la tenuta D-H con «Parla».
5. `ContextRingUiTest`: `focusJoinsFieldToVoiceButton`, `reducedMotionJoinsWithoutSpring`, «Invia in coda» accanto
   all'anello sul telefono stretto.
6. `ComposerLandscapeKeyboardTest` (`longDraftStaysUnderTheBar`) e `ComposerUnderVeilTest`
   (`editingPillStaysBelowTheVeilAndCancels`) coi limiti veri sotto il velo P-77a.
7. `ComposerPopoverTest`: il disco di Invio da 34 dp e la tinta della barra (aria-icone-vetro), il contesto, i due tocchi su
   Invio, piu' le prove del pannello del «+».

Ripristinati anche, come su `main`: `ChatPageTest` (l'item della tastiera ultimo e senza semantica, «Parla»), `ChatRevealTest`,
`ChatScrollPageTest`, `ChatTopVeilImeTest`, `PlusAfterRotationTest`, `UiCorrectionsTest`, `ComposerTestHost` (che ora avvolge
il composer con `ChatPlusHost`, come la `ChatRoute`). `ComposerShim.kt` e' tolto.

### 4.2 Prove del pannello e delle novita' (nomi nuovi sotto i 50 caratteri)
- `ChatScrollPageTest` (pagina vera): `plusPanelUnderComposerAndJumpPill` (composer 8 dp sopra il pannello, la capsula in
  fondo al composer, la pillola ↓ alla stessa distanza di prima, chiuso il composer torna giu'),
  `plusPanelTakesKeyboardPlaceNoJump` (tastiera → pannello → tastiera giu' senza spostare il composer).
- `ComposerPopoverTest`: `plusKeepsDraftAndSendCloses`, `pluginPageAndBackReturns`, `reducedLargePanelsRemainScrollable`,
  `plusSaysItClosesAndTabEntersPanel`, `panelsCloseWhenTheChatChanges` (contesto e «+»).
- `ComposerLandscapeKeyboardTest`: `plusWithKeyboardTakesTheKeyboardPlace`, `keyboardThatStaysUpStillOpensThePanel`,
  `hardwareKeyboardOpensRightAway`, `portraitWithKeyboardOpensRightAway` (l'anello), `plusThenRingOpensOnlyTheLastPanel`.
- `FieldC6cTest` sul composer ibrido: il «+» con fonti, scanner e Gallery finta, «Cosa vuoi fare», la pillola e la sua X,
  niente «Pensa», il suggerimento una volta sola, `ringBeforeSendNeverSends`, il tasto incolla solo con un link o
  un'immagine negli appunti, `fieldRestsOnOneLine`.
- Invariate e verdi: `CropOnlyTest`, `FieldMotionTest`, `WebPillVmTest`, `ReplyHapticsTest.confirmLandsInHapticTrace`,
  `ForceWebSearchTest`, `ComposerActionsHintStoreTest`, `ExperienceArchitectureTest` (col pannello ospitato).

**Cambiate di oggetto** (erano del menu di vetro del «+», che il pannello sostituisce): in `ComposerPopoverTest` il raggio di
32 dp del menu (P-71), il menu sopra la barra alzata (due prove), il menu fermo durante il volo, il tocco fuori che chiude,
i menu in orizzontale; in `ComposerLandscapeKeyboardTest` il «+» che aspettava la tastiera (ora la tastiera la sostituisce).

### 4.3 Build
Sulla Cloud VM, un giro solo con `--continue`: `:app:assembleDebug :app:verificaMetodiDexDebug :app:lintDebug
:app:assembleProva :app:lintVitalProva :app:verificaMetodiDexProva` passano (R8 e lint con CameraX/`engine-scan` compresi).
**La VM non ha la chiave `pampa`:** Gradle lo dice e firma la `prova` (e la release) con la chiave di debug. R8, risorse
ridotte, `lintVitalProva` e il controllo dei metodi non dipendono dalla firma e valgono; l'APK `prova` della VM non e' quello
da installare: la `prova` firmata va assemblata sul PC. `lintDebug`: 0 errori, 42 avvisi (dipendenze e versioni, 3
`TrustAllX509TrustManager` di librerie), nessuno nei file toccati qui.

| Variante | Metodo piu' grande (soglia 60.000) | Piu' grande di PampAI (soglia 20.000) |
|---|---|---|
| `debug` | 28.949 unita', `org.bouncycastle…FPREngine.<clinit>` | 11.280 unita', `ResearchRunner.runTranche` |
| `prova` | 10.982 unita', `AiOrchestrator.askInternal` | 6.332 unita', `ResearchRunner.runTranche` |

I numeri sono quelli della prima versione: il composer ibrido non tocca i metodi piu' grandi.

`git diff --check 1ee5fe46..HEAD`: pulito. `engine/` pulito su `2f13ea06`; `core-assistant/schemas` invariato.

## 5. `fluidAssistantField` rinviato: le quattro richieste all'engine

Il campo dell'engine (`FluidScreen(search = fluidAssistantField(…))`) e' stato provato nelle tappe 3-5 e tolto dalla chat
finche' l'engine non chiude le quattro richieste gia' mandate al suo thread:
1. **Ricomposizione della lista:** ogni tasto rifa' la `FluidSearchSpec` e `FluidScreen` ricompone il corpo, item della
   lista compresi (viola § 9.8.6 della .6b3). Richiesta: un cambio della sola `search.query` non rifa' il contenuto.
2. **`contentMaxWidth` sul campo:** la colonna di 600 dp vale per la lista, non per il campo in basso.
3. **L'etichetta del microfono:** `FluidSearchTrailing.voice` dice «Dettatura» (`FluidSearchLabels.dictate`); serve un nome
   dall'app («Parla»).
4. **`toolbarSearchNatural` in orizzontale:** con la tastiera e una bozza lunga l'editor del campo che cresce riporta limiti
   sopra la finestra anche con `maxLines = 1` (`FluidToolbarSearch.kt:1872`).

Col campo dell'engine mancavano anche, per com'e' fatto (un tasto solo), «Invia in coda» accanto allo Stop e il «+» di
vetro separato; il composer di oggi li ha. Il passaggio si rifa' quando le quattro richieste sono chiuse.

## 6. Limiti e cose da sapere
1. **Il pannello in una finestra bassa:** alto quanto la tastiera vista (o 300 dp piu' la barra, di serie), in orizzontale
   sul telefono lascia poco sopra di se'; il composer resta in vista solo se ci sta. Leggendo `FluidAttachmentPanelHost`, la
   quota della tastiera si impara quando due letture uguali di `ime` si susseguono, ma `snapshotFlow` non ripete i valori
   uguali: il pannello sembra usare l'altezza di serie, o quella della tastiera aperta al momento del tocco. Da guardare nel
   collaudo; se si conferma, e' una richiesta all'engine.
2. **La striscia di Gallery:** le foto toccate sono legate agli allegati nel vassoio (fino a 3 allegati complessivi senza
   doppio conteggio): toglierne una dalla striscia la toglie anche dal vassoio e viceversa. Senza una sorgente di altre app
   la striscia non c'e' (niente `READ_MEDIA_IMAGES`).
3. **P-07:** la miniatura che arriva e l'allegato pronto stanno insieme per il tempo dell'uscita dell'effetto.
4. **Il raggio di 32 dp (P-71)** era del menu di vetro del «+»: il pannello di `engine-media` ha la sua forma.
5. **Tab:** dal «+» aperto si entra nel pannello; Maiusc+Tab segue l'ordine normale.

## 7. Esiti da sapere
- La suite completa e' passata al primo giro, senza flake.
- Non verificati (senza dispositivi, per vincolo): la resa del vetro e del pannello, TalkBack vero, il 200 % e l'RTL sul
  telefono, lo scanner con la fotocamera vera, la scoperta di MyCloud Gallery vera (provata con la sorgente finta), la
  classificazione dei link negli appunti da Android 12 (provata col tipo `text/uri-list`).

## 8. Richieste all'orchestratore
- La `prova` firmata: la Cloud VM non ha la chiave `pampa` (Gradle ripiega sulla firma di debug); `:app:assembleProva` firmato
  va fatto sul PC.
- Le quattro richieste del § 5 restano aperte all'engine (piu' il § 6.1 se il collaudo la conferma).
- Nel collaudo: il «+» con e senza tastiera (nessun salto, composer appoggiato sul pannello, pillola ↓ sopra), Tab dal «+»,
  il pannello col testo al 200 % e in orizzontale, scanner, incolla di uno screenshot e di un link, ritaglio, la bolla che
  sale con e senza «Riduci movimento», `Confirm`, «Parla» e «Invia in coda» con TalkBack.
