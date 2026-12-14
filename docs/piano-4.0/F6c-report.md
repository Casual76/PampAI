# Report · F12.pampai.6c — Il campo

- **Ramo:** `f12/6c-campo`, worktree `D:\t3-worktrees\pampai\f12-6c`, build `D:/pampai-build/f12-6c`. Base `c77bcf08`
  (`main@1ee5fe46` + il brief). Niente push.
- **Engine:** R38 `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`, non toccato (`engine-doctor.ps1`: «Tutto a posto»).
- **In breve:** le cinque tappe sono fatte. La chat usa il campo dell'engine (`FluidScreen(search = fluidAssistantField(…))`)
  con l'anello nello slot P-70, il pannello del «+» di `engine-media` al posto della tastiera con «Cosa vuoi fare» (C7),
  il solo ritaglio (P-06), la consegna animata (P-07), il tasto incolla, lo scanner, `Confirm` all'invio e la domanda che
  sale dal campo (C10). Room resta alla v15. Nessun dispositivo usato.

## 1. I commit

| Commit | Tappa | Cosa copre |
|---|---|---|
| `5a207a2d` | 1 · C7 nel nucleo | `ComposerActionKind`, `forceWebSearch` (`AssistantRequest`, `PromptContext`), la riga nel contesto in coda, il gruppo del web nel primo giro, il ripiego di `cerca_web` su `ProviderAdmissionDenied`, `composer_actions_hint_seen` |
| `4616193a` | 2 · Dipendenze e manifest | `engine-media`, `engine-editor`, `engine-scan` in `:feature-assistant`; `CAMERA` e la fotocamera facoltativa; `FluidScanActivity.theme` col tema di PampAI |
| `3742c3b9` | 3 + 4 · Il campo e il pannello | `ChatField` (`fluidAssistantField`, P-70, vassoio, `FluidPasteButton`), `PlusPanel` (`FluidAttachmentPanelHost`/`FluidAttachmentPanel`, fonti, Gallery, scanner, «Cosa vuoi fare», conversazione), P-06, P-07, il suggerimento della prima volta, le prove adeguate |
| `80897704` | 5 · C10 del campo | `Confirm` in `send`/`editAndResend`, `FieldRise` (la bolla che sale con `FluidMotion.standard()`), prove |
| (questo) | report | `docs/piano-4.0/F6c-report.md` |

Le tappe 3 e 4 stanno in un commit: il «+» del campo apre il pannello che avvolge la schermata, e i due nascono nello stesso
composable (`ChatField`); separarli avrebbe voluto dire un campo intermedio col menu di prima, che non serve a nessuno.

## 2. I file

**`core-assistant`** (`C/` = `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/`):
- `C/chat/ComposerActions.kt` (nuovo) — `ComposerActionKind`: `WebSearch` acceso; `Chart` (.21a), `Page` (.21b), `Image`
  (.25), `LiveVoice` (.26) col loro posto e `shipped = false`, quindi non compaiono. Nessun «Pensa di più».
- `C/prompt/PromptBuilder.kt` — `PromptContext.forceWebSearch`, `FORCE_WEB_SEARCH_LINE`, la riga in `buildTurnContext` prima
  dei ricordi. `buildSystem` non cambia.
- `C/runtime/AssistantRuntime.kt` — `AssistantRequest.forceWebSearch`.
- `C/runtime/AssistantEngine.kt` — `forceWebSearch` nel `PromptContext` della domanda; `forcedWebGroups(…)` aggiunge
  `PampaiGroup.WEB` ai gruppi fissi del primo giro (come un plugin). L'anello (`estimateContext`) non cambia.
- `C/tools/web/WebTools.kt` — `CercaWebTool`: un `ProviderAdmissionDenied` (che e' una `CancellationException` di nome) ora
  ripiega su DuckDuckGo; un annullamento vero passa (`ensureActive`).
- `C/settings/PampaiSettingsStore.kt` — `composerActionsHintSeen`, `markComposerActionsHintSeen()`, chiave
  `composer_actions_hint_seen` (assente = non visto).

**`feature-assistant`** (`F/` = `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/`):
- `F/chat/ChatComposer.kt` — riscritto: `ComposerState` (il testo vive in un `FluidComposerState`), `ChatField`,
  `ChatFieldMetrics` (bordo del campo, velo letto dentro la schermata, righe chieste), `DeliveryTile`, `AttachmentTile`,
  `CropDialog`, `exportCrop`.
- `F/chat/PlusPanel.kt` (nuovo, al posto di `PlusMenu.kt`) — il pannello del «+».
- `F/chat/ChatFieldRise.kt` (nuovo) — `FieldRise`, `Modifier.fieldRise`, `fieldRiseSpec`.
- `F/chat/ChatRoute.kt` — `ChatField { field -> FluidScreen(search = field, …) }`, `extraBottomPadding` senza composer,
  niente item della tastiera, la pillola ↓ con `aboveField`, `readVeil`, `FieldRise` sulle bolle.
- `F/chat/ChatViewModel.kt` — `webSearchNext`/`setWebSearchNext`, `QueuedQuestion.forceWebSearch`, la pillola in coda e
  di ritorno nel campo, `attachNow`, `replaceAttachment`, `actionsHintSeen`/`markActionsHintSeen`, `Confirm`.
- `F/chat/SendAdmission.kt`, `F/chat/AttachmentFiles.kt` (`cropSource`, `newCropFile`), `F/theme/PampaiScanTheme.kt`.
- `feature-assistant/build.gradle` — i tre moduli dell'engine.

**`app`:** `AndroidManifest.xml` (`CAMERA`, `android.hardware.camera` e `camera.any` facoltative), `PampaiApplication.kt`
(`installPampaiScanTheme` con `dagger.Lazy<EngineSettingsStore>`).

**Non toccati:** `engine/`, `core-assistant/schemas/` (**Room v15**), `piano.md`, `STATO.md`, `AssistantComposer.kt`
(l'overlay di sistema resta su `AssistantComposer(inlineField = false)`), `SessionBar`/`SessionOverlay`. I due `AskInput`
di `AssistantEngine` hanno ancora `strictToolExecution = true` (PA-03, riprovato in `ForceWebSearchTest`).

## 3. Le scelte

### 3.1 C7 — «Cerca sul web»
- La pillola vive nel `ChatViewModel` (`webSearchNext`), come «Pensa più a fondo» di prima: si accende dalla fila «Cosa vuoi
  fare», si toglie con la X, parte con la domanda (`AssistantRequest.forceWebSearch`) e si spegne all'invio. In coda viaggia
  in `QueuedQuestion`; tolta dalla coda torna nel campo; una chat nuova la spegne.
- Nel nucleo solo una riga in coda: `Richiesta dell'utente: cerca sul web prima di rispondere (usa cerca_web per dati
  aggiornati e cita le fonti).` La riga resta nella storia (spiega perche' quella risposta ha cercato), i ricordi no.
- Il gruppo del web entra fra i gruppi fissi del primo giro come quello di un plugin: con il router di casa questo salta lo
  stadio 1, come gia' fa il plugin; il resto il modello lo apre con `apri_categoria`/`cerca_strumenti`.
- PA-06: con «Solo modelli gratuiti» la guardia ferma il plugin web di OpenRouter prima dell'invio (`AiError.RateLimited`,
  0 POST) e `cerca_web` ripiega sul motore pubblico; ora ripiega anche su `ProviderAdmissionDenied`.
- Il suggerimento della prima volta e' una pillola discreta nel vassoio («Novità: nel + trovi «Cosa vuoi fare»»), segnata
  come vista appena compare (`composer_actions_hint_seen`); resta finche' non si apre il «+», non la si toglie o non parte
  una domanda. Il flusso parte da «visto» finche' le impostazioni non sono lette, cosi' non lampeggia.

### 3.2 Il campo (tappa 3)
- `fluidAssistantField` con il «+» nello slot `leading` (`FluidCapsuleAction`, ruota a 45° e dice «Chiudi il menu…»),
  l'anello in `beforeTrailing` (P-70) e il vassoio in `pills`. Il permesso del microfono lo chiede PampAI
  (`requestMicPermission = false`, PA-04 col suo «no»). L'apertura del campo la tiene la chat (`active`): il silenzio
  iniziale della voce lo apre.
- Le righe: `fieldLinesBelowVeil` come prima, ma il velo si legge **dentro** la schermata (`ChatFieldMetrics.readVeil()`
  nell'`overlay`): fuori dalla schermata `topOverlayInset()` non vale (difetto trovato e corretto durante le prove).
- L'alone solo durante la voce (`halo = voiceActive`): a riposo e mentre Aria scrive il fondo resta neutro (aria-minimale).
- La guardia dello Stop dopo l'invio (`STOP_GUARD_MS`) e la tenuta `SENT_HOLD_MS` (D-H) restano nel campo; l'engine
  aggiunge il suo cancello (niente doppio invio, 345 ms sull'orologio vero).
- `FluidPasteButton` per `Image` e `Link`: si mostra solo se `rememberFluidPasteOffer(kind).available` (che non legge il
  contenuto); l'immagine si allega (con la consegna animata), il link va in coda alla bozza.

### 3.3 Il pannello (tappa 4)
- `FluidAttachmentPanelHost` avvolge la pagina: il pannello sta al posto della tastiera e il campo resta fermo. Dentro,
  «Allegati» con `FluidAttachmentPanel`: la striscia della prima sorgente di un'altra app scoperta con
  `FluidMediaSources.discover` (cercata la prima volta che si apre il «+»), poi Fotocamera, Foto (Photo Picker), File,
  «Scansiona un documento» (`FluidScanDocumentContract`, `FluidScanOutput.Pdf`). Sotto «Cosa vuoi fare» e «Conversazione»
  (Strumenti con la sua pagina e Indietro, Nuova conversazione, Nuova chat temporanea). Il pannello scorre tutto insieme.
- Con `CAMERA` dichiarato Android rifiuta `ACTION_IMAGE_CAPTURE` senza permesso: «Fotocamera» chiede il permesso al tocco e
  con un «no» lo dice.
- P-06: una foto nel vassoio si tocca e si apre `FluidImageEditor` con `rememberFluidImageCropperState` (`cropOnly`) in un
  dialogo a tutto schermo; «Fine» esporta in `cache/ritagli/ritaglio-….jpg` (senza posizione) e `replaceAttachment` mette il
  ritaglio al posto dell'allegato. L'originale non si tocca.
- P-07: una foto che arriva (Photo Picker, fotocamera, incolla, Gallery) ha la sua miniatura con
  `FluidDeliveryThumbnailEffect`; l'esito arriva da `ChatViewModel.attachNow`.

### 3.4 C10 (tappa 5)
- `Confirm` dal `ChatViewModel` quando la domanda parte o va in coda (anche «Modifica e rinvia»); lo suona `ReplyHaptics`
  e finisce in `FluidHapticTrace`.
- La domanda che parte dal campo arma `FieldRise`; la sua bolla (salvata, viva di una chat nuova, o in coda) sale di 56 dp
  e si accende con un movimento solo (`FluidMotion.standard()`), nel disegno: `revealTurn` non cambia. «Riduci movimento»:
  subito al suo posto.

## 4. Le prove

**Suite completa, XML freschi** (cartelle svuotate prima; `--rerun` dopo ogni task):

| Modulo | XML | Prove | Fallite | Errori | Saltate |
|---|---:|---:|---:|---:|---:|
| `core-assistant` | 149 | 1.163 | 0 | 0 | 0 |
| `feature-assistant` | 100 | 682 | 0 | 0 | 0 |
| `app` | 18 | 138 | 0 | 0 | 0 |

### 4.1 `feature-assistant`
I 100 XML sono di un giro intero del modulo (`--rerun`, cartella svuotata) fatto dopo quello dei tre moduli insieme: in
quello `UiCorrectionsTest.rootPickerFavoriteSearchAndImageRecovery` era caduta una volta (§ 6), e il rilancio della sola
classe aveva sostituito la cartella dei risultati.

**Nuove prove** (nomi sotto i 50 caratteri):
- `ForceWebSearchTest` (core): `forceWebSearchAddsTurnContextLineOnly`, `forceWebSearchPreloadsWebTools`,
  `autoWebSearchStillWorksWithoutPill`, `forceWebSearchFreeOnlyFallsBackToPublicWeb`, `composerActionsHaveNoThinkMore`.
- `ComposerActionsHintStoreTest` (core): `composerActionsHintPersists`.
- `FieldC6cTest`: il «+» con fonti, scanner e Gallery finta (`FluidFakeMediaSource.sample`), «Cosa vuoi fare», la pillola
  e la sua X, niente «Pensa», il suggerimento una volta sola, l'anello P-70 che non invia, il tasto incolla solo con un link
  o un'immagine negli appunti, una riga a riposo.
- `CropOnlyTest`: `cropExportKeepsTheOriginal`.
- `FieldMotionTest`: `FieldRise`, la molla `standard()` o `snap()`, il movimento e lo scatto, la consegna P-07 con e senza
  movimento ridotto.
- `WebPillVmTest`: la pillola con l'invio e in coda, di ritorno dalla coda, il ritaglio al suo posto, `Confirm` all'invio e
  in coda.
- `ReplyHapticsTest.confirmLandsInHapticTrace`.

**Prove adeguate al campo dell'engine** (a riposo il campo e' un tasto e l'editor nasce aperto: `openField()` lo apre;
`fieldBounds()` ne misura il vetro; l'invio dalle prove passa dall'azione IME; dopo un invio si aspetta il cancello):
`ChatPageTest`, `ChatScrollPageTest`, `ChatTopVeilImeTest`, `ChatRevealTest`, `FollowUpsUiTest`, `ReadingWidthTest`,
`ContextRingUiTest`, `ComposerLandscapeKeyboardTest`, `ComposerUnderVeilTest`, `ComposerPopoverTest` (riscritta: 6 prove
sul pannello), `StopGuardLookTest`, `PlusAfterRotationTest`, `UiCorrectionsTest`, `ExperienceArchitectureTest`.
`ComposerShim.kt` (solo prove) monta il campo vero per le prove scritte col `Composer(…)` di prima.

**Prove tolte o cambiate di oggetto** (il disegno di prima non c'e' piu'): `PlusSignInkTest` (l'inchiostro del «+» di
vetro separato); in `ComposerPopoverTest` il disco di Invio da 34 dp, la tinta della barra, il raggio di 32 dp del menu, il
menu sopra la barra alzata, il menu fermo durante il volo e Tab nel menu; `StopGuardLookTest.stopLooksInactive…` (il colore
«in attesa» dello Stop) diventa `stopIgnoresQuickSecondTap`; `ContextRingUiTest.reducedMotionJoins…` e
`focusJoinsFieldToVoiceButton` (il vetro che si allungava fino al microfono) diventano
`ringBeforeTrailingAndSendTakesMicPlace`; `ComposerLandscapeKeyboardTest.plusThenRingWhileWaiting…` (il «+» non aspetta piu'
la tastiera: il pannello ne prende il posto).

**Build:** `:app:assembleDebug :app:assembleProva :app:lintVitalProva :app:verificaMetodiDexDebug
:app:verificaMetodiDexProva` passano (R8 e lint con CameraX/`engine-scan` compresi).

| Variante | Metodo piu' grande (soglia 60.000) | Piu' grande di PampAI (soglia 20.000) |
|---|---|---|
| `debug` | 28.949 unita', `org.bouncycastle…FPREngine.<clinit>` | 11.280 unita', `ResearchRunner.runTranche` |
| `prova` | 10.982 unita', `AiOrchestrator.askInternal` | 6.332 unita', `ResearchRunner.runTranche` |

`git diff --check c77bcf08..HEAD` e `1ee5fe46..HEAD`: puliti. `engine/` pulito su `2f13ea06`; `core-assistant/schemas`
invariato.

## 5. Limiti e compromessi del campo dell'engine (R38)

1. **Il microfono si chiama «Dettatura»** per TalkBack: `FluidSearchTrailing.voice` usa `FluidSearchLabels.dictate` e non
   prende un nome dall'app (prima «Parla», `FluidChatStrings.voiceStart`). *Richiesta all'engine:* il nome della faccia
   del microfono in `fluidAssistantField`/`FluidSearchTrailing.voice`.
2. **Un tasto solo:** mentre Aria lavora il tasto e' lo Stop; la domanda in coda parte dall'invio della tastiera (il campo
   dell'engine, F6B.7). Il secondo tasto «Invia in coda» del composer di prima non c'e'.
3. **Il «+» sta dentro il vetro del campo** (slot `leading`), non piu' un tasto di vetro separato come in § 3.4 / aria-minimale.
4. **La colonna di lettura:** sullo schermo largo la lista resta nella colonna di 600 dp, il campo no: `contentMaxWidth`
   non vale per la barra. *Richiesta all'engine:* una larghezza massima per il campo in basso di `FluidScreen`.
5. **Prestazioni (§ 9.8.6 della .6b3):** ogni tasto rifa' la `FluidSearchSpec` (la domanda cambia) e `FluidScreen`
   ricompone il corpo, item della lista compresi (`FollowUpsUiTest` ora lo stampa invece di vietarlo). *Richiesta
   all'engine:* che un cambio della sola domanda della ricerca non rifaccia il contenuto della lista.
6. **Il disegno di prima non c'e' piu':** la tinta della barra quando si puo' inviare e il disco da 34 dp (aria-icone-vetro),
   lo Stop piu' chiaro mentre ignora i tocchi; ora sono le facce del tasto dell'engine. Il vetro che si allunga fino al
   microfono e' quello dell'engine (P-70).
7. **Orizzontale con bozza lunga:** PampAI chiede all'engine una riga sola sotto il velo (provato), ma in Robolectric il
   nodo dell'editor del campo che cresce riporta limiti sopra la finestra anche con `maxLines = 1` (la misura «naturale»
   di `toolbarSearchNatural`, `FluidToolbarSearch.kt:1872`). La resa vera del vetro e della pillola «Modifico il
   messaggio» va guardata nel collaudo; se si vede anche li', e' una richiesta all'engine.
8. **La striscia di Gallery:** i numeri delle foto toccate valgono per l'apertura del pannello; toglierne una dalla striscia
   non toglie l'allegato (si toglie dal vassoio). Senza una sorgente di altre app la striscia non c'e' (niente
   `READ_MEDIA_IMAGES`); le foto del telefono passano dal Photo Picker.
9. **P-07:** la miniatura che arriva e l'allegato pronto stanno insieme per il tempo dell'uscita dell'effetto.
10. **Il margine in basso** e' quello della barra dell'engine (`ChatPageTest.composerLeavesRoomForHomeGesture` passa ancora:
    almeno 20 dp sopra i gesti); `ariaBottomClearance` resta per la cronologia.
11. **`AssistantComposer`**: il ramo in linea (`inlineField = true`, `ChatInputRow`) non lo usa piu' nessuno; resta intatto
    per l'overlay e si toglie con la .8a.

## 6. Esiti da sapere
- Nel primo giro completo `UiCorrectionsTest.rootPickerFavoriteSearchAndImageRecovery` (il selettore dei modelli, non il
  campo) e' caduta una volta a `UiCorrectionsTest.kt:112` con il PC carico; rilanciata da sola la classe passa (17/17).
- Non verificati (senza dispositivi, per vincolo): la resa del vetro e dell'alone, TalkBack vero, il 200 % e l'RTL sul
  telefono, lo scanner con la fotocamera vera, la scoperta di MyCloud Gallery vera (provata con la sorgente finta), la
  classificazione dei link negli appunti da Android 12 (provata col tipo `text/uri-list`).

## 7. Richieste all'orchestratore
- Le richieste all'engine dei §§ 5.1, 5.4, 5.5 (e 5.7 se il collaudo la conferma).
- Nel collaudo del campo: orizzontale con tastiera e bozza lunga, pillola «Modifico il messaggio», pannello del «+» col
  testo al 200 %, scanner, incolla di uno screenshot e di un link, ritaglio, la bolla che sale con e senza «Riduci
  movimento», `Confirm`.
