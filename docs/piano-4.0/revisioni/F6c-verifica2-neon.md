# Verbale di verifica 2 — PampAI `F12.pampai.6c · Il campo` ("Ibrido pulito")

- **Ruolo:** Revisore indipendente Giro 2 (Gemini 4 Neon)
- **Worktree:** `D:\t3-worktrees\pampai\f12-6c` (ramo `f12/6c-campo`)
- **Commit verificato:** `49c00badd6839a58f8f96395e0d455a8772afc04`
  - **Micro-delta Giro 2:** `116e2c70..49c00bad` (1 commit `49c00bad`, 11 file, `+828 / -108`)
  - **Delta intero sottofase:** `1ee5fe46..49c00bad` (9 commit, 36 file)
- **Submodule `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (R38, pulito)
- **Modalità verifica:** sola lettura su sorgenti, test e `engine/` R38 · **Gradle NV · dispositivo NV**
- **Riferimento Giro 1:** `docs/piano-4.0/revisioni/F6c-verifica1-neon.md`
- **Verdetto finale:** **`SI UNISCE`** (0 bloccanti · 0 da correggere · 1 nuova nota minore + note residue da collaudo vivo)

---

## 1. Controlli meccanici e invarianti

| Controllo | Esito | Evidenza sui sorgenti / git |
|---|---|---|
| `git rev-parse HEAD` | OK | `49c00badd6839a58f8f96395e0d455a8772afc04` su ramo `f12/6c-campo` |
| `git status --short` (prima del verbale) | OK | Vuoto (worktree pulito) |
| `git diff --check 116e2c70..49c00bad` | OK | Exit `0`, zero errori di whitespace |
| `git diff --check 1ee5fe46..49c00bad` | OK | Exit `0`, zero errori di whitespace |
| `engine/` fermo a R38 e pulito | OK | `git -C engine rev-parse HEAD` == `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`; `git -C engine status --short` vuoto |
| File protetti invariati (`1ee5fe46..49c00bad`) | OK | Nessuna modifica in `core-assistant/schemas/` (Room resta **v15**), `piano.md`, `STATO.md`, `AssistantComposer.kt`, `SessionBar` / `SessionOverlay` |
| Nomi nuovi `@Test` < 50 caratteri | OK | **7** nuovi `@Test` nel micro-delta `116e2c70..49c00bad` (massimo: `galleryStripPicksThreeAndRemovesFromTray`, **40** caratteri; 0 violazioni); **46** nel delta intero `1ee5fe46..49c00bad` (massimo: `forceWebSearchFreeOnlyFallsBackToPublicWeb`, **42** caratteri; 0 violazioni) |
| PA-18 (segreti / `local.properties`) | OK | Nessun segreto letto, stampato o citato |

---

## 2. Verifica puntuale dei rilievi di Giro 1 (B1–B2, C1–C7)

### Bloccanti

#### B1 — `CropDialog` con modal host locale (`ChatComposer.kt:946-1037`, `CropOnlyTest.kt:111-145`) — **CHIUSO**
- `CropDialog` crea `localModal = rememberFluidGlassModalHostState()` (`ChatComposer.kt:979`) e, dentro il contenuto di `Dialog`, fornisce `CompositionLocalProvider(LocalFluidGlassModalHostState provides localModal)` (`ChatComposer.kt:1001`) e monta `FluidGlassModalHost(localModal, localBackdrop)` (`ChatComposer.kt:1033`) nella **stessa finestra Android del `Dialog`** sopra `FluidImageEditor`.
- La conferma di scarto interna di `FluidImageEditor` (`confirmDiscard`) e quella di `onDismissRequest` (`backConfirm`) si presentano ora sopra il cropper e restano visibili e cliccabili; il blocco definitivo segnalato al Giro 1 è eliminato.
- **Doppio backdrop verificato senza problemi:** `rememberGlassBackdrop()` imposta `layerBackdrop.onDemand = true` (`GlassMaterial.kt:247`), quindi `localBackdrop` non registra nessun frame durante la modifica del ritaglio (zero lettori quando `localModal` è vuoto) e registra solo su richiesta quando si apre la conferma di scarto, senza interferire con il backdrop interno di `FluidImageEditor`. `fluidGlassModalObscured()` nasconde correttamente l'editor all'accessibilità mentre la conferma è aperta.
- **`onDismissRequest` (`ChatComposer.kt:982-995`):** blocca la chiusura mentre `exporting == true`, chiude `backConfirm` se aperto, chiude `aspectPanel` prima di chiedere conferma, apre `backConfirm` su `hasChanges == true` e chiama `onDismiss()` altrimenti. Vedi comunque la nota minore **N7** sulla riga 988 (`if (localModal.isPresenting) return@Dialog`).
- **Prova `CropOnlyTest.cropDialogCancelConfirmWorksInModalRoot` (`CropOnlyTest.kt:111-145`):** monta `CropDialog` dentro `PampaiTheme` + `SessionModalRoot(1L)` (stessa struttura di `PampaiRoot`), applica `FluidImageEditorTags.Rotate`, tocca `FluidImageEditorTags.Cancel`, verifica `strings.discard` visibile e cliccabile, accerta la chiusura senza export (`open == false`, `croppedCount == 0`) e l'assenza di file residui in `cache/ritagli/`.

#### B2 — `PlusPanel` ↔ `FluidAttachmentPanel` e stato sincronizzato in `ChatPlus` (`ChatComposer.kt:300-438, 488, 555-556, 577-578, 861-863`, `PlusPanel.kt:70-135`, `FieldC6cTest.kt:208-253`) — **CHIUSO**
Verificati tutti i casi limite sullo stato `remoteLinks` / `remotePending` / `pendingLink` / `remoteJobs` / `knownAttachments`:
1. **0 esterni + 3 Gallery:** `linked` cresce con `attachments.size`, quindi `external = (attachments.size - linked).coerceAtLeast(0)` resta `0` e `maxStripAttachments` resta `3`; tutte e 3 le foto sono selezionabili e la 4ª si ferma (`atLimit = true`).
2. **1 esterno + 2 Gallery:** `external` resta `1`, `maxStripAttachments` vale `2`; con 2 foto Gallery `attached.size == 2 >= 2`, la 3ª foto Gallery (4º allegato totale) è bloccata.
3. **Deselezione dalla striscia (`removeRemote`):** cancella l'eventuale job in volo, toglie la chiave da `remotePending` e `deliveries`, marca eventuali voci in `pendingLink` come `cancelled = true`, e se già collegata in `remoteLinks` trova l'allegato per identità (`===`) e invoca `onRemoveAttachment(at)`.
4. **Rimozione dalla X del vassoio (`syncAttachments`):** `LaunchedEffect(state.attachments)` rimuove da `remoteLinks` ogni coppia il cui allegato non è più presente in `attachments`, liberando subito la spunta e il contatore nella striscia.
5. **Deselezione in volo o nel fotogramma `pendingLink`:** `activeRemoteKeys` include `remotePending` e `pendingLink` non cancellati, quindi la cella resta deselezionabile; se il tocco avviene mentre la consegna è nel fotogramma `pendingLink`, `entry.cancelled = true` fa rimuovere subito l'allegato appena `syncAttachments` lo aggancia (`toRemove.sortedDescending().forEach(onRemoveAttachment)`).
6. **Ritaglio di una foto Gallery (`onAttachmentReplaced`):** `Composer` (`ChatComposer.kt:861-863`) chiama `plus.onAttachmentReplaced(attachment, cropped)` prima di `actions.onReplaceAttachment(index, cropped)`, aggiornando sia `remoteLinks` sia `knownAttachments` così che la spunta nella striscia resti sincronizzata col ritaglio e la deselezione rimuova l'allegato ritagliato.
7. **Cambio chat (`plus.clear()`):** annulla tutti i job di `deliveries` e `remoteJobs` e azzera tutte le strutture; l'invio su nuova chat (stesso `chatKey`) svuota `state.attachments` e `syncAttachments` ripulisce `remoteLinks`.
8. **Prova `FieldC6cTest.galleryStripPicksThreeAndRemovesFromTray` (`FieldC6cTest.kt:208-253`):** seleziona 3 foto reali da `FluidFakeMediaSource`, verifica 3 allegati nel vassoio, verifica il blocco della 4ª, deseleziona la 2ª dalla striscia verificando il calo a 2 nel vassoio, e seleziona poi la 4ª verificando il ritorno a 3. Prova pienamente discriminante.

### Da correggere

#### C1 — `FluidBackHandler` su `PlusPage.Main` (`ChatComposer.kt:491-492`, `PlusPanel.kt:90-91`, `ComposerPopoverTest.kt:238-250`) — **CHIUSO**
- `ChatPlusHost` registra `FluidBackHandler(enabled = panel.isOpen) { panel.close() }` (`ChatComposer.kt:492`) **dopo** `backToBranch()` di `ChatRoute.kt:293` e **prima** di `FluidAttachmentPanelHost` (che ospita `PlusPanel` con il suo `FluidBackHandler(enabled = page == PlusPage.Plugins) { onPage(PlusPage.Main) }` a `PlusPanel.kt:91`).
- L'ordine LIFO è esatto: `PlusPage.Plugins` → `PlusPage.Main` → chiusura pannello `+` → `backToBranch()` / pagina.
- `ComposerPopoverTest.backClosesPlusPanelOnMainPage` verifica Indietro su `PlusPage.Main`, in aggiunta a `pluginPageAndBackReturns` su `PlusPage.Plugins`.

#### C2 — Reset `webSearchNext` e `deepNext` al cambio chat (`ChatViewModel.kt:1581-1582, 1641-1648`, `WebPillVmTest.kt:117-128`) — **CHIUSO**
- `ChatViewModel.clearComposer()` azzera sia `deepNext.value = false` sia `webSearchNext.value = false` (`ChatViewModel.kt:1581-1582`).
- Verificati tutti i chiamanti (`acceptHandoff`, `newConversation`, `openConversation`):
  - in `openConversation`, per `conversationId != previousId`, `clearComposer()` azzera la pillola della chat lasciata; l'eventuale `releaseQueue()` subito dopo preserva coerentemente solo ciò che apparteneva a una domanda in coda (`backToField`);
  - in `newConversation`, i reset dopo `releaseQueue()` garantiscono comunque campo pulito su nuova chat.
- `WebPillVmTest.openAndNewChatClearWebPill` verifica entrambi i percorsi (`open(2L)` e `newConversation()`).

#### C3 — `CancellationException` in `mediaSources` (`ChatComposer.kt:534-545`) — **CHIUSO**
- Sostituito `runCatching` con `try { mediaSources(context) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }`. Chiudere il `+` prima della fine della scoperta non fissa più `remote = emptyList()`.

#### C4 — Consegne P-07: race su cambio chat, `key(delivery)`, `CancellationException`, X reale (`ChatViewModel.kt:1920-1931`, `ChatComposer.kt:331-365, 482-487, 787-791, 887-907`, `WebPillVmTest.kt:146-197`, `FieldC6cTest.kt:256-281`) — **CHIUSO**
- `ChatViewModel.attachNow` cattura `epoch = composerEpoch.value` e `chatId = runtime.activeConversationId.value` prima di `withContext(Dispatchers.IO) { load(uri) }` e scarta il risultato se `epoch != composerEpoch.value || (chatId != null && runtime.activeConversationId.value != chatId)`.
- `ChatPlusHost` chiama `plus.clear()` al cambio di `chatKey` (`ChatComposer.kt:485`), cancellando i job in volo e svuotando `deliveries`.
- `ChatPlus.attach` gestisce `CancellationException` ripulendo `remotePending` e `deliveries` e rilanciando `e`.
- `DeliveryTile` è avvolto in `key(delivery)` (`ChatComposer.kt:788`) e passa `onCancel = { plus.cancelDelivery(delivery) }` come `onRemove` con etichetta semantica `"Annulla foto in arrivo"`.
- Coperto dalle due nuove prove discriminanti `WebPillVmTest.attachNowDropsResultAfterChatSwitch` (con `SlowProvider` bloccato su `CompletableDeferred`) e `FieldC6cTest.deliveryTileShowsInFlightAndCancels` (con `CompletableDeferred` in volo e click su `"Annulla foto in arrivo"`).

#### C5 — Pulizia file temporanei `cache/ritagli/` e fotocamera + guardia doppio tocco «Fine» (`AttachmentFiles.kt:17-29`, `ChatComposer.kt:498-526, 955-1049`, `CropOnlyTest.kt:87, 143-144`) — **CHIUSO**
- `CropDialog` scrive `source` su `Dispatchers.IO` (`LaunchedEffect(attachment)` con `catch (CancellationException) { created?.delete(); throw e }` e `onNotice(CROP_OPEN_FAILED)` su fallimento) e lo elimina in `DisposableEffect(source) { onDispose { file?.delete() } }`.
- `exportCrop` elimina `target` in un blocco `finally` (`ChatComposer.kt:1047-1049`), quindi sia su successo sia su errore/cancellazione.
- `onDone` è protetto da `exporting` (`if (exporting) return@FluidImageEditor`), rilancia `CancellationException` e segnala l'errore con `onNotice(CROP_EXPORT_FAILED)`.
- `AttachmentFiles.newCameraCapture(context)` espone sia `file` sia `uri`; `ChatPlusHost` salva `cameraUri` e `cameraPath` in `rememberSaveable`, pulisce `file` su `!saved`, su fallimento di `cameraLauncher.launch` (mostrando `CAMERA_UNAVAILABLE`) e nel `finally` di `ChatPlus.attach` tramite `onSettled`.
- Verificato in `CropOnlyTest` (`assertFalse(target.exists())` e `cache/ritagli` vuoto alla chiusura).

#### C6 — `KEYBOARD_ITEM_KEY` con `windowInsetsPadding` (`ChatRoute.kt:764-766`, `F6c-report.md:97`) — **CHIUSO**
- Sostituito `windowInsetsBottomHeight(...)` con `Spacer(Modifier.windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)))` (e rimosso l'import inutilizzato).
- Rispetta `consumeWindowInsets` di `FluidAttachmentPanelHost` senza introdurre semantica né ricomposizioni della `LazyColumn`; la sezione § 3.2 di `F6c-report.md` è stata allineata.

#### C7 — Disarmo `FieldRise` su cancellazione preflight + copertura delle prove (`ChatRoute.kt:445-465`, test in `CropOnlyTest`, `ComposerPopoverTest`, `FieldC6cTest`, `WebPillVmTest`) — **CHIUSO**
- `ChatRoute.kt:460-463` avvolge `send` / `editAndResend` in `try { ... } catch (e: CancellationException) { rise.disarm(); throw e }`, evitando che `FieldRise` resti armato se l'utente preme Stop durante il preflight.
- Le 7 prove nuove/potenziate (`cropExportKeepsTheOriginal` con EXIF GPS reale e rotazione 120×80 → 80×120, `cropDialogCancelConfirmWorksInModalRoot`, `galleryStripPicksThreeAndRemovesFromTray`, `deliveryTileShowsInFlightAndCancels`, `backClosesPlusPanelOnMainPage`, `openAndNewChatClearWebPill`, `editAndResendUsesWebPillAndConfirms`, `attachNowDropsResultAfterChatSwitch`) sono mirate, compilabili sui simboli verificati dell'engine R38 e genuinamente discriminanti.

---

## 3. Controllo regressioni e miglioramenti collaterali in `49c00bad`

- **N3 (chiuso in `49c00bad`):** `PlusPanel.kt:107-118` usa `rememberUpdatedState` sulle 4 callback delle fonti con `remember` senza chiave spuria `remote`; `ChatComposer.kt:581` fa toggle `actions.onWebSearch(!model.webSearch)` invece di forzare `true`. Nessuna regressione su `FieldC6cTest.webActionArmsPillAndCloses`.
- **N5 (migliorato in `49c00bad`):** `cropping` usa `rememberSaveable` (`ChatComposer.kt:690`, con reset sicuro se l'indice non è più valido o non è un'immagine); `AttachmentTile` (`ChatComposer.kt:911-936`) elimina il `Box` esterno con `contentDescription` duplicato; `CropDialog` sposta `AttachmentFiles.cropSource` su `Dispatchers.IO`.
- **Nessuna regressione rilevata** su manifest, purezza di `:core-assistant`, file protetti, `engine/` o prove `.6b`.

---

## 4. Note residue (non bloccanti)

- **N7 (nuova, minore) — Tasto Indietro di sistema dentro `CropDialog` con conferma aperta da «Annulla» (`ChatComposer.kt:988`):** in `CropDialog`, `Dialog.onDismissRequest` esegue `if (localModal.isPresenting) return@Dialog`. Quando l'utente apre la conferma toccando il tasto **«Annulla»** dell'editor (`FluidImageEditor` apre il proprio `FluidConfirmationDialog` in `localModal` con `backConfirm == false`), i tasti «Scarta» / «Continua a modificare» e il tocco fuori funzionano regolarmente (nessuna trappola), ma premere il tasto Indietro di sistema viene ignorato invece di chiudere la conferma perché `FluidPredictiveBackHandler` di `FluidGlassModalHost` si registra sul dispatcher dell'Activity e non su quello della finestra `Dialog`. Sostituire la riga 988 con `if (localModal.isPresenting) { localModal.dismissTop(); return@Dialog }` allineerebbe anche il gesto Indietro su quella conferma (opzionale prima del merge o da verificare sul Tab S9).
- **Note già note dal Giro 1 (non bloccanti / collaudo vivo):** restano valide **N1** (bug `snapshotFlow` in `engine-media` fuori perimetro `.6c`), **N2** (micro-dettagli `QuickCommands`/`startVoice` con pillola web), **N4** (doppia `rememberFluidPasteOffer`), **N5** (residui `ContextRing` ↔ `+` via TalkBack e continuità visiva `FieldRise` `LiveBubble` → `UserBubble`) e **N6** (**obbligatorio prima della chiusura definitiva:** esecuzione Gradle locale, APK `prova` firmato sul PC locale e collaudo vivo sul Tab S9, poiché questa verifica è **Gradle NV · dispositivo NV**).

---

## 5. Verdetto finale

**Verdetto: `SI UNISCE`** (**Gradle NV · dispositivo NV**).

Tutti i **2 bloccanti (B1–B2)** e tutti i **7 punti da correggere (C1–C7)** del Giro 1 risultano chiusi correttamente nel commit `49c00bad`, con controlli meccanici puliti e copertura di test adeguata. Prima della chiusura operativa della sottofase restano i soli passi fuori perimetro di questa verifica sola-lettura: suite Gradle locale, build firmata `prova` e collaudo vivo sul Tab S9.
