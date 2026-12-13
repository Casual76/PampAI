# Verbale di verifica indipendente — PampAI `F12.pampai.6b3` (Tappe 5–8 su anteprima R38 + C-6b3)

- **Ruolo:** Critico Indipendente (Gemini 4 Neon xhigh)
- **Worktree:** `D:\t3-worktrees\pampai\f12-6b3`
- **Commit verificato:** `bb097067de926113ca3948b17103bee874975013`
- **Delta esaminato:** `e5aa421..bb09706` (43 file; commit: `b666a880` Tappa 5a, `a6003b19` Tappa 5b, `bf180abc` Tappa 6, `9034a029` Tappa 7, `ecf44ad3` report T6–7, `93599f7e` Tappa 8, `bb097067` report finale)
- **Engine agganciato:** `35bafaddc529c5329f5ecae57abae5e5f8b503af` (`HEAD^{tree}` `9301b4a2e3d4d805476e1be4cc495eb5ac6fd37e`, pulito)
- **Modalità verifica:** sola lettura su sorgenti, test, engine `35bafadd`, git, artefatti XML/APK/catture su disco · **Gradle NV · dispositivo NV** · `local.properties` e segreti mai letti
- **Riferimenti:** `docs/piano-4.0/F6b3-brief.md`, `docs/piano-4.0/F6b3-report.md` (§§ 15–20), sorgenti `engine/` @ `35bafadd`, regole `fluid-engine` (`SKILL.md`)
- **Verdetto finale:** **`CORREGGERE PRIMA DEL COLLAUDO`** (**0 bloccanti (`B-`) · 2 da correggere (`DC-1`, `DC-2`) · 6 note (`N-1`..`N-6`)**)

---

## 1. Controlli meccanici e vincoli immutabili

| Controllo | Esito | Evidenza sui sorgenti / git |
|---|---|---|
| `HEAD` esatto e stato worktree | OK | `bb097067de926113ca3948b17103bee874975013`; `git status --short` pulito prima della stesura del presente verbale |
| `git diff --check 5e16433..bb09706` | OK | Exit `0`, zero errori di whitespace o marcatori di conflitto |
| `engine/` e `engine.properties` | OK | `git -C engine rev-parse HEAD` == `35bafaddc529c5329f5ecae57abae5e5f8b503af`, `HEAD^{tree}` == `9301b4a2e3d4d805476e1be4cc495eb5ac6fd37e`, `git -C engine status --short` vuoto; modificati esclusivamente nel commit orchestratore `b666a880` (Tappa 5a) |
| File protetti e Room v15 (`5e16433..bb09706`) | OK | Zero diff su `core-assistant/schemas/` (Room resta **v15**), `docs/piano-4.0/piano.md`, `STATO.md`, tutti gli `AndroidManifest.xml` (zero nuovi permessi/provider), e file di produzione del composer (`ChatComposer`, `AssistantComposer`, `ComposerPopover`, `PlusMenu`, `ContextRing`; toccato solo il test `ComposerPopoverTest.kt` per sostituire `AriaUserBubble` con `FluidUserBubble`) |
| `AskInput(strictToolExecution = true)` | OK | Intatto in tutti e 3 i siti di produzione: `AssistantEngine.kt:907` (`askInput`), `AssistantEngine.kt:1732` (`estimateContext`) e `AssistExecutor.kt:391` |
| Divieti DC-3 e DC-4 | OK | Nessun pollice (`ThumbUp`/`ThumbDown`) né «Pensa di più» nei sorgenti |
| Ripieghi `.6b1`/`.6b2` non toccati | OK | Intatti «Seleziona testo» (P-43, `SelectTextSheet`), `AriaChips.repair` + protezione codice in linea (P-60, `AriaChips.kt` e `AriaMarkdown.protectInlineCode`), `ChatOriginRow` (P-82), `suggestionCapsule` (D8 / P-84); rimossi solo i due ripieghi in perimetro `.6b3`: `AriaUserBubble` (Tappa 6) e `FollowAtRestRule` (Tappa 7) |
| 7 fallimenti § 15.4 fuori `.6b3` non mascherati | OK | Confermati negli XML freschi in `D:\pampai-build\f12-6b3\`: `AriaDrawerTabletTest` × 2 (P-55), `AssistProvidersTest` × 2 (P-37), `FreeOnlyTest` × 3 (P-37) — nessuno mascherato |
| Nomi nuovi `@Test` in `e5aa421..bb09706` (< 50 car.) | OK | Tutti i **44** `@Test` aggiunti/rinominati sono sotto soglia; massimo esatto **37 caratteri** (`engineExtractsThreeFollowUpsCleanText`, `FollowUpsEngineTest.kt:110`) |
| Rimozione `AriaUserBubble` | OK | File eliminato; **0 occorrenze** di `AriaUserBubble` fuori da `docs/` |
| Zero chiamate a `revealLatest` nella chat | OK | **0 occorrenze** in `src/main/`; presente solo nei test unitari di `ChatFollowTest.kt` (scenario P-67 engine) e nell'asserzione negativa `ChatPageTest.kt:311` |
| Regole `fluid-engine` | OK | Nessun `RoundedCornerShape`, nessun `tween`/`spring`/`keyframes` fuori `FluidMotion`, nessun nuovo colore hardcoded nei file aggiunti/modificati (`Color(0x...)` solo preesistenti sui loghi in `AriaBrands.kt:97, 100`) |

---

## 2. Audit approfondito del codice di produzione (Tappe 5b, 6, 7, 8)

### 2.1 Tappa 5b (`a6003b19` — adattamenti minimi all'anteprima R38)

- **`ProviderId.MISTRAL` (P-37):**
  - `PampaiAssistTranscriber.kt:348, 364`: `MISTRAL` raggruppato con `GROQ, OPENROUTER` per lingua ISO-639-1 a 2 lettere e `OPENROUTER_FORMATS` — coerente con `engine-ai/.../provider/TranscriptionCodec.kt:61–67` (`transcribeMultipart` con `language = it.substringBefore('-')`).
  - `ContextMeter.kt:234, 322`: `historyBudget = 60_000` e `AttachmentTokens.image = openAiStyle`.
  - `AriaBrands.kt:41`: `ProviderId.MISTRAL -> AriaBrand.Mistral`.
  - `FaultWire.kt:95, 158, 198, 271, 309, 344`: tutti e 6 i `when` di simulazione guasti coperti.
- **`MarkdownCode.kt:64–65`:**
  - `val opens = mark != null && !(mark[0] == '`' && bare.indexOf('`', match.range.last + 1) >= 0)` riproduce esattamente `FluidMarkdownParser.fenceOpen` (`engine-ui/.../FluidMarkdownParser.kt:442–448`), preservando la parità con il parser R38 senza rimuovere `AriaChips.repair`.
- **Adattamenti test (`CopioneTest`, `AssistExecutorTest`, `AriaChipsTest`, `ChatFollowTest`, `FreeOnlyTest`):**
  - Nessun mascheramento: `CopioneTest.kt:211` riflette `, mistral assente`; `AssistExecutorTest.kt:487` passa dal tipo ignoto `[[chip:apri]]` al tipo noto `[[apri:Meteo]]` (P-60); `AriaChipsTest.kt:26–99` verifica sia il comportamento R38 sia il ripiego `.6b2` su input R36; `FreeOnlyTest.kt:120–167, 304` stubba entrambi gli overload `internal` a 6 e 7 parametri di `AiHttp.postJson(ByteArray)` e aggiunge `withTimeout(10_000)` per rendere deterministico il deadlock P-37 senza mascherare alcuna delle 3 cadute reali.

### 2.2 Tappa 6 (`bf180abc` — bolla domanda C11, P-63 + P-83)

- **`AriaQuestion.kt:17–38`:** centralizza `Shape = FluidBubbleDefaults.TailShape`, `Collapse = FluidBubbleCollapse()`, `Tail = true`, `Glass = false`, `Strings = AriaChatStrings`, `colors() = FluidBubbleDefaults.neutralColors()` (verificato in `FluidQuestion.kt:111–113`: `onSurface` al 9,5 % su `background`), e le chiavi salvabili univoche per conversazione (E-8): `messageKey`, `liveKey`, `queuedKey`, `assistKey`.
- **Tutti e 4 i siti verificati:**
  1. `UserBubble` (`ChatMessages.kt:207–262`): `FluidUserBubble` con `markdown = true`, `links = true`, `onLinkClick = null`, `collapse`, `shape`, `colors`, `glass = false`, `tail = true`, `strings = AriaChatStrings`, `messageKey = AriaQuestion.messageKey(message.conversationId, message.id)`. `BELOW_OUTDENT` (`15.dp`, nota 17), `VersionSwitcher`, `FluidSmallAction` matita e `attachments` (miniature foto e chip documenti) tutti intatti; Copia e Modifica usano ancora `message.text` invariato.
  2. `LiveBubble` (`ChatMessages.kt:771–784`): stessi parametri, solo azione Copia, `messageKey = AriaQuestion.liveKey(conversationId)` (passato da `ChatRoute.kt:701`).
  3. `QueuedBubble` (`ChatMessages.kt:318–339`): `FluidQueuedBubble` con gli stessi parametri e `messageKey = AriaQuestion.queuedKey(conversationId, index)` (passati da `ChatRoute.kt:710–711`); con `tail = true` / `markdown = true`, `legacy` in `FluidChatBubbles.kt:239–242` è `false`, quindi niente attenuazione alfa né clip sulla codina. *(Vedi Nota **N-2** per il caso di due domande in coda nella stessa chat.)*
  4. `AssistFileChatRoute.kt:416–429`: `FluidUserBubble` con `markdown = false`, `links = false`, `onLinkClick = null`, `collapse = AriaQuestion.Collapse`, `shape`, `colors`, `glass = false`, `tail = true`, `strings = AriaQuestion.Strings`, `messageKey = AriaQuestion.assistKey(chatId, turn.seq)`. Nessun duplicato possibile perché la lista di «Dalle app» usa già `key = { "turn-${it.seq}" }` (:350).

### 2.3 Tappa 7 (`9034a029` — turni, scorrimento, pillola ↓, P-45 + P-67)

- **`ChatTurns.kt:12–62`:**
  - `chatTurns(messages)` accoppia `USER` + `ASSISTANT` (`next.parentId == null || next.parentId == current.id`) con chiave `turnKey(current.parentId) = "turn-${parentId ?: 0L}"`; gestisce domande parziali (`answer = null`) e risposte orfane (`"turn-a-${current.parentId ?: current.id}"`).
  - **Unicità delle chiavi in `LazyColumn` verificata:** `MessageTree.path` (`MessageTree.kt:30–34, 109–119`) produce sempre una catena semplice dalla radice alla foglia con guardia anti-ciclo, quindi al più il nodo radice ha `parentId == null` e ogni nodo successivo ha `parentId == prev.id` distinto; il prefisso `"turn-a-"` separa gli orfani dai turni utente e `LiveBubble` (`"turn-0"`) è mutuamente esclusivo con `turns` (`state.messages.isEmpty()`). Collisioni di chiave impossibili.
- **`ChatRoute.kt` (lista, `ChatFollow`, `ChatJumpButton`):**
  - `ChatFollow(scroll)` è composto **una sola volta** fuori dalla lista (`ChatRoute.kt:235`).
  - Ogni turno usa `fluidChatTurn(scroll, key = turn.key)` (:635) con `Spacer(24.dp)` sul primo turno senza `ChatOriginRow` (:638) e `Spacer(26.dp)` tra domanda e risposta (:659). `LiveBubble` usa `fluidChatTurn(scroll, key = turnKey(null))` (:691) con `Spacer(24.dp)` (:692) e `Arrangement.spacedBy(26.dp)` (`ChatMessages.kt:769`): transizione live → Room senza salto.
  - Restano item normali `remoto`, `provenienza`, `saluto`, `coda-$index` e `KEYBOARD_ITEM_KEY`.
  - `ChatJumpButton` (`ChatJumpButton.kt:36–60`, `ChatRoute.kt:556–565`): `visible = scroll.positioned && !scroll.following.value && hasTurns` (mai sulla pagina vuota), `FluidGlassIconButton` con `ArrowDownward` e `"Vai in fondo"`, posizionamento `BottomCenter` + `navigationBarsPadding()` + `imePadding()` + `padding(bottom = bottomInset + composerHeightDp + 8.dp)` (stessa catena del composer + altezza misurata + 8 dp, disegnato prima del `Box` del composer nello z-order), `FluidMotion` fade+scale istantaneo con «Riduci movimento», tap `scroll::jumpToEndAndFollow`.
  - `ChatFollow.kt:1–112`: `FollowAtRestRule` rimossa pulitamente (decisione supportata da tutte e 3 le prove di crescita verdi col recupero spento); il registro `debug` legge `scroll.following` (`seguito acceso`/`seguito spento`) e `logRevealTurn` scrive solo `domanda in cima turno=<n>` (mai testo dei messaggi).
  - Nota 16 (`slotCuts`, `MessageSlot` taglio netto intatto) e N-T3 (`ChatReveal` intatto): verificati.
- **I 6 percorsi di `revealTurn`, `onStarted` e `cancelReveal` (`ChatRoute.kt:242–286, 366–454, 628`, `ChatViewModel.kt:353–357, 1113–1118, 1785–1790`):**
  - `ChatViewModel.send` e `editAndResend` invocano `onStarted` **solo** nel ramo immediato dopo `submitPrepared(question) == true`, mai quando accodano (`runtime.isBusy`) o falliscono.
  - Chiavi corrette su invio (`turnKey(foglia)`), modifica e rinvia (`turnKey(target.parentId)`), rigenera/varianti/chiedi-a (`regenerateTurnKey`), suggerimento pagina vuota (`turnKey(null)`), suggerimento di seguito (`turnKey(foglia)`).
  - **Due difetti concreti individuati in `ChatRoute.kt:242–286`:**
    1. **DC-1 (race condition su coda dopo turno fallito, `ChatRoute.kt:269–286`):** manca il controllo sullo stato `live` iniziale (`queuedStartLive`), per cui un `AssistantState.Failed` residuo del turno precedente azzera `awaitingQueuedQuestion` prima che la domanda in coda arrivi in Room, saltando `revealTurn`.
    2. **DC-2 (ramo morto `live is AssistantState.Idle` in `cancelReveal`, `ChatRoute.kt:252–261`):** `ChatUiState.live` trasforma `AssistantState.Idle` in `null` (`ChatViewModel.kt:551`), rendendo `live is AssistantState.Idle` sempre falso.

### 2.4 Tappa 8 (`93599f7e` — suggerimenti di seguito C5, P-46)

- **`FollowUpPolicy.AVAILABLE = true`** (`FollowUps.kt:26`).
- **Allineamento prompt / `AskInput.followUps` / `estimateContext` (`AssistantEngine.kt:777, 806, 850, 910, 1683, 1702, 1735`):**
  - Un unico booleano `followUpsEnabled = followUpsBefore(surface, mode)` alimenta sia `PromptContext.followUps` sia `AskInput.followUps` (`FollowUpPolicy.COUNT = 3` oppure `0`), sia nella domanda reale (`prepareAsk`/`askInput`) sia nell'anello del contesto (`estimateContext`). Allegati, condivisioni, blocco, letture esterne e turno privato non alterano mai prompt né `AskInput.followUps` (cache fornitore preservata).
- **Guardia dex e pulizia in `AssistantEngine.kt:475–477, 971–998, 2036–2079`:**
  - Tutta la logica nuova è in funzioni proprie fuori dalle fasi di `answerTurn` (`applyFollowUps`, `followUpsApart`, `stripFollowUpMarkers`): nessuna crescita del metodo più grande di PampAI (`+0` unità in `debug` e `prova`).
  - `followUpsApart` su **ogni** superficie (1) rimuove sempre `segue` da `result.chips` senza mai promuoverlo a suggerimento, (2) rimuove sempre `[[segue:…]]` fuori dal codice da `result.answer` via `MarkdownCode.mapProse` preservando recinti e codice in linea, (3) applica `FollowUpPolicy.afterTurn` su tutte le 7 condizioni del § 3.1 (incluso `locked` esteso a `deviceLocked()` e `attachments` esteso a `history.parts` per replay) e `FollowUpPolicy.clean` con le `appLabel` reali da `run.catalog.rawSets`.
  - Il risultato pulito fluisce coerentemente in Room (`conversations.complete(messageId, result.answer, result.chips, result.followUps)`, `:942`), `AssistantState.Done(..., followUps = result.followUps)` (`:1128–1132`), `ExecutionResult` (`:1172`), `autoTitle` (`:1167`) e `history.conversation.exchanges[run.turnBase]` (`:989–996`).
- **`ConversationsRepository.kt:1014–1021, 1499, 1519–1524`:** `splitChips` separa `actionOnly` e `followUps` dalla colonna `chipsJson` esistente (Room v15 invariato); `pathExchanges` popola `Exchange.followUps` lasciando `Exchange.chips` privo di `segue`.
- **Markdown e streaming (`AriaMarkdown.kt:33`, `ChatMessages.kt:567, 804`):** `fluidAssistantMarkdownOptions(followUps = FollowUpPolicy.COUNT)` su `AriaMarkdownOptions` (usato anche da overlay e anteprima sollevata), su `AssistantMessage` e su `LiveBubble`, anche con interruttore spento; `AriaMarkdown.shown` intatto; `LiveBubble` non mostra mai suggerimenti.
- **UI fila unica, reattività e isolamento ricomposizioni (`AnswerChipRow.kt:62–140`, `ChatMessages.kt:549–560`, `ChatRoute.kt:237, 335–342, 410–416, 665, 682`, `ChatViewModel.kt:311–314`):**
  - E-4 rispettato: `AnswerChipRow` resta in fondo ad `actions` (ordine § 5 preservato: testo → ricevute → azioni → al più una card → fila unica chip+seguiti).
  - Cap a 4 con chip d'azione prima (`shownChips = chips.take(4)`, `remaining = 4 - shownChips.size`), mai scalzati.
  - Visibilità reattiva: solo sull'ultima risposta (`shown.id == lastTurnAnswerId`), `settled && message.status == MessageStatus.DONE && !failed && !cancelled`, `followUpsEnabled && composer.text.isEmpty() && attachmentsEmpty && micOff`.
  - **Isolamento ricomposizioni verificato:** `ChatRoute` non legge `composer.text` in composizione; `showFollowUps` è una lambda stabile (`remember(composer, followUpsEnabledState)`) che cattura `State<Boolean>` stabili (`followUpsEnabledState`, `attachmentsEmptyState`, `micOffState`), passata solo all'ultima risposta (`AlwaysFalse` sulle altre) e letta esclusivamente nel `derivedStateOf` interno ad `AnswerChipRow`. Al primo tasto si ricompone solo `AnswerChipRow` dell'ultima risposta (e `Composer`), zero ricomposizioni degli item precedenti.
  - Dissolvenza `FluidMotion.fadeIn()`/`fadeOut()` (istantanea con «Riduci movimento»), **zero vibrazioni** alla comparsa.
  - `FollowUpChip`: `FluidChip` (come chip d'azione), icona `Icons.Rounded.SubdirectoryArrowRight` con `contentDescription = null` e `graphicsLayer { scaleX = if (isRtl) -1f else 1f }`, TalkBack `"Suggerimento: $text"` con `Role.Button` (da `FluidChipCore:1317`). *(Vedi Nota **N-4**.)*
  - Tocco: `currentComposer.fill(suggestion)` se `viewModel.state.value.anyBusy` (incluso overlay), altrimenti `viewModel.send(suggestion, onStarted = { currentRevealTurn(turnKey(foglia)) })` in modo testo con `strictToolExecution = true`.
- **Impostazioni (`AssistantSettingsItems.kt:199, 274–291`, `SettingsDirectory.kt:128`):** toggle e parole di ricerca automaticamente visibili con `FollowUpPolicy.AVAILABLE = true`.

---

## 3. Audit qualità delle prove e coerenza del report (`F6b3-report.md` §§ 15–20)

### 3.1 Discriminanza delle prove aggiunte

La suite aggiunta nelle Tappe 6–8 è complessivamente molto solida, reale e discriminante:
- **`AriaQuestionTest.kt` (9 prove):** verifica span reali (`Bold`, `Italic`, `Monospace`) e testo puro (`2*3*4`, `a*b`, `snake_case`, `# titolo`), compattazione 20 righe / 450 car. / sotto soglia, TalkBack completo (`Mostra tutto`, `Compatta`, `CustomActions`, testo intero in `ContentDescription`), `StateRestorationTester` + reset al cambio chat su tutte e tre le bolle, pixel reali (`captureRoboImage`) per colore (±2/canale) e codina P-83 (`endPx > 10 && startPx == 0`) in chiaro/scuro × LTR/RTL su salvata, viva e coda, allegati + matita, assenza `AriaUserBubble`.
- **`ChatTurnsTest.kt` (4 prove):** raggruppamento, stabilità chiavi su versioni, parziali/orfani, e prova reale su `ChatViewModel` che `onStarted` non scatti mai in coda né su rifiuto e `queuedStarts` non scatti su `unqueue`.
- **`ChatScrollPageTest.kt` (13 prove sulla pagina vera `ChatRoute` con regola Compose v2):** copre live→saved `turn-0`, invio in cima + seguito, percorsi `revealTurn` e coda (acceso vs spento — *manca però il caso coda dopo `Failed`, legato a **DC-1***), domanda lunga compatta in cima, risalita 4 px + 2 s ferma + pillola ↓ + ritorno col dito, posizionamento pillola anche con tastiera simulata *(vedi **N-1** sul controllo «1 fotogramma» ridotto)*, `questionOnTopWithKeyboard` con e senza coda, Nota 16 taglio netto + nessun salto > 48 dp, `StateRestorationTester` a seguito acceso e spento, e le due prove N-T3 sulla pagina vera.
- **`ChatFollowTest.kt` (+2 prove):** le 3 prove decisive P-67 girano davvero con `local = false` (solo `FluidFollowBottom`) inclusa `growthInAnchoredTurnReachesBottom`; `rawDeltaUpStopsFollow` è verde in suite; `performScrollToIndex(10)` documentata con causa esatta nell'engine (`FluidFollowBottom.kt:801`).
- **`FollowUpsEngineTest.kt` (+4 prove) + `FollowUpsTest.kt` (+1) + `ConversationsTreeRepositoryTest.kt` + `CopioneSeguitiTest.kt`:** verificano sul motore vero `AskInput.followUps`, `strictToolExecution = true`, `estimateContext`, `ChipParser` E-5, tutti i 7 casi bloccati, la prova diretta di `followUpsApart` (inclusa non-promozione dei `segue` da `chips`), la soglia minima di 2, l'allineamento delle costanti con `ChipParser` e `Exchange.followUps`.
- **`FollowUpsUiTest.kt` (7 prove) + `FollowUpSettingsTest.kt`:** il contatore di ricomposizione (`LocalTurnComposeProbe` su `"turn-0"` in `firstKeyHidesWithoutRecomposingList`) è realmente discriminante sulla pagina vera; la prova RTL (`talkBackDescriptionRoleAndRtlArrow`) cattura bitmap reali LTR vs RTL dell'icona e controlla il mirroring pixel per pixel (`diffMirrored < diffDirect / 4`); streaming chunk-per-chunk copre sia `AssistantMessage` sia `LiveBubble` con interruttore spento.
- **Mutazioni § 9.9 (1–13):** tutte e 13 corrispondono a prove reali e discriminanti verificate nei sorgenti.

### 3.2 Coerenza numerica di `docs/piano-4.0/F6b3-report.md` §§ 15–20

Verifica incrociata con `git log` e artefatti reali in `D:\pampai-build\f12-6b3\`:
- **Commit SHA:** tutti esatti (`b666a880`, `a6003b19`, `bf180abc`, `9034a029`, `ecf44ad3`, `93599f7e`, `bb097067`).
- **XML freschi (`D:\pampai-build\f12-6b3\*\test-results\testDebugUnitTest\`):**
  - `core-assistant`: 147 XML · 1.157 prove · 5 fallite · 0 errori · 0 saltate (esatto).
  - `feature-assistant`: 95 XML · 664 prove · 2 fallite · 0 errori · 0 saltate (esatto).
  - `app`: 18 XML · 138 prove · 0 fallite · 0 errori · 0 saltate (esatto).
  - Totale: **260 XML · 1.959 prove · 7 fallite** (tutte e 7 le sole cadute § 15.4 fuori `.6b3`).
- **APK in `D:\pampai-build\f12-6b3\consegna\`:**
  - `app-debug-93599f7e.apk`: 135.671.116 byte, SHA-256 `4ad9f15a54db7c3c43d788e24ba4f5391ac10d94cb1df00be54319773954fbf9` (match esatto).
  - `app-prova-93599f7e.apk`: 19.726.622 byte, SHA-256 `ca6076d2fdb1721b1b8ffc5b74b53a9adb50c04ba4640b6f36507584718be396` (match esatto).
- **Catture `D:\pampai-build\f12-6b3\confronto-bolla\`:** presenti tutti e 4 i file (`chiaro-confronto.png`, `scuro-confronto.png`, `rtl-confronto.png`, `misure.txt`); i numeri della tabella § 16.1 corrispondono al byte a `misure.txt`.

---

## 4. Rilievi classificati

### Bloccanti (`B-…`)
*Nessuno.*

### Da correggere (`DC-…`)

#### `DC-1` — Race condition in `ChatRoute.kt:269–286`: una domanda in coda partita dopo un turno `Failed` perde `revealTurn`
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt:269–286` (in interazione con `ChatViewModel.kt:353–357`, `:500–552`, `:1052`, `:1138–1145`).
- **Problema:** Quando il turno precedente fallisce (`AssistantState.Failed`) con una domanda già in coda, `ChatViewModel.flushQueue(Failed)` avvia la coda (`!current.isBusy && current !is Cancelled`). In `queuedAdmission`, `submitPrepared(question)` imposta `runtime.stateFlow.value = Working` e immediatamente dopo incrementa `_queuedStarts.value++` (`ChatViewModel.kt:355`). Tuttavia `_queuedStarts` è raccolto direttamente da `ChatRoute`, mentre `state.live` attraversa `liveAnswer` → `throttledState` (che può trovarsi in `delay(66)` dopo l'ultimo `Answering`) → `combine` → `stateIn`. Quando `LaunchedEffect(scrollKey, queuedStarts, state.messages, state.live)` gira sul nuovo `queuedStarts` mentre `state.live` porta ancora il vecchio `AssistantState.Failed` del turno fallito:
  1. `:271–273` imposta `awaitingQueuedQuestion = true`;
  2. `:279` `fresh == null` (la domanda non è ancora stata inserita in Room);
  3. `:282–283` valuta `else if (state.live is AssistantState.Failed || state.live is AssistantState.Cancelled)` sul vecchio `Failed` e rimette subito `awaitingQueuedQuestion = false`.
  All'arrivo della domanda in Room, `revealTurn` non viene più chiamato (violando il percorso 6 del § 2.3). Lo stesso file aveva già previsto questo problema 15 righe sopra con `revealStartLive` (`:243, :256`), ma la guardia manca qui.
- **Fix minimo:**
  1. In `ChatRoute.kt:269–286`, salvare `var queuedStartLive by remember(scrollKey) { mutableStateOf<AssistantState?>(null) }` impostato a `queuedStartLive = state.live` quando `queuedStarts != handledQueuedStart`, e condizionare `:282` con `state.live !== queuedStartLive && (state.live is AssistantState.Failed || state.live is AssistantState.Cancelled)`.
  2. Aggiungere in `ChatScrollPageTest` un caso in cui la domanda in coda parte mentre il turno precedente si è chiuso in `AssistantState.Failed`, verificando che `revealTurn` venga comunque chiamato all'arrivo della domanda in Room (con `following == true`).

#### `DC-2` — Ramo morto `live is AssistantState.Idle` nella guardia `cancelReveal` (`ChatRoute.kt:252–261`)
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt:252–261` (in relazione a `ChatViewModel.kt:551`).
- **Problema:** `ChatViewModel.kt:551` mappa `live = live.takeIf { it != AssistantState.Idle }`, quindi `state.live` non è mai `AssistantState.Idle` bensì `null`. Di conseguenza `live is AssistantState.Idle` a `ChatRoute.kt:257` è sempre falso (codice morto): se un invio in attesa di Room torna a `Idle` (`state.live == null`) prima della scrittura in Room, `scroll.cancelReveal()` non viene invocato e l'ancora resta pendente fino al timeout di 5 s dell'engine (che ripiega su `revealLatest()`).
- **Fix minimo:** in `ChatRoute.kt:242–261`, tracciare anche `var revealSawBusy by remember(scrollKey) { mutableStateOf(false) }` (azzerato in `revealTurn`, impostato a `true` quando `live?.isBusy == true` nell'effetto) e sostituire la condizione `:256–258` con:
  `scroll.awaitingTurn.value && !present && (((live is AssistantState.Failed || live is AssistantState.Cancelled) && live !== revealStartLive) || (live == null && revealSawBusy))`.
  *(Così si gestisce anche il caso in cui `revealStartLive` era `null` prima dell'arrivo di `Working` e poi `live` torna a `null`.)*

### Note (`N-…`, non bloccanti)

- **`N-1` (`ChatScrollPageTest.kt:438–440`):** in `jumpPillRulesPositionAndReduced`, `dragList(...)` chiama già `tick(25)` al termine del gesto (`:152`), quindi il successivo `tick(2)` verifica la pillola a ~27 fotogrammi dall'`up()` e non realmente entro 1–2 fotogrammi. Aggiungere un parametro opzionale `settleTicks` a `dragList` renderebbe più stretta la verifica sull'ingresso istantaneo con «Riduci movimento».
- **`N-2` (`ChatRoute.kt:706–713`, `AriaQuestion.kt:34`):** `queuedKey(conversationId, index)` rispetta § 1.1 ed E-8 tra conversazioni diverse, ma con due domande lunghe accodate nella stessa conversazione la rimozione/partenza della prima fa scalare la seconda a `coda-0`, ereditandone l'eventuale stato espanso. Un id stabile su `QueuedQuestion` eviterebbe lo scambio in una futura pulizia.
- **`N-3` (`ChatRoute.kt:366–375, 394–398`):** `onRegenerate`, `onRegenerateWith` e `onRewrite` chiamano `currentRevealTurn(key)` subito dopo `viewModel.regenerate(...)` (asincrono). Se il `preflight` di `regenerateNow` fallisce (es. immagini incompatibili su «Chiedi a ‹servizio›»), il turno esistente viene comunque portato in cima; un `onStarted` anche su `regenerate` eliminerebbe il micro-spostamento in quel caso limite.
- **`N-4` (`AnswerChipRow.kt:122–139` vs `engine-ui/.../FluidControls.kt:1192, 1306`):** `FollowUpChip` usa `FluidChip` come richiesto dal brief § 3.6; in `engine-ui` `FluidChipCore` imposta `maxLines = 1` sull'etichetta e `semantics { this.selected = selected }`. Nel collaudo su emulatore conviene osservare E2 (200 % su 320 dp con seguiti lunghi verso i 60 caratteri) ed E1 (TalkBack reale per verificare l'assenza di doppia lettura o annunci `"non selezionato"`).
- **`N-5` (`AssistantEngine.kt:989–996`, `FollowUpsEngineTest.kt`):** nessuna prova asserisce direttamente lo stato di `conversation.exchanges[base].followUps` in memoria (cache RAM / `saveExchange`) dopo `applyFollowUps` su un caso bloccato; la logica è corretta alla lettura, ma una verifica diretta lo blinda da future regressioni.
- **`N-6` (`docs/piano-4.0/F6b3-report.md:357`):** nel § 15 la riga su `AskInput(strictToolExecution = true)` cita solo `AssistExecutor.kt:391` omettendo `AssistantEngine.kt:907` e `:1732` (entrambi comunque intatti e confermati nel § 20.4).

---

## 5. Verdetto finale e lista fix minimi prima del collaudo

**Verdetto: `CORREGGERE PRIMA DEL COLLAUDO`**

Il lavoro delle Tappe 5–8 è di qualità elevata, fedele al brief `F6b3-brief.md` e all'anteprima R38 + C-6b3 (`35bafadd`), privo di violazioni dei vincoli immutabili e sostenuto da prove solide e numeri coerenti con gli artefatti su disco. Restano **due difetti puntuali da chiudere nello stesso blocco di `ChatRoute.kt:242–286`** prima di rigenerare gli APK di collaudo:

1. **Chiudere `DC-1` (`ChatRoute.kt:269–286`):** aggiungere `queuedStartLive` al cambio di `queuedStarts` e condizionare `:282` con `state.live !== queuedStartLive`, più test in `ChatScrollPageTest` per partenza coda dopo `AssistantState.Failed`.
2. **Chiudere `DC-2` (`ChatRoute.kt:242–261`):** sostituire il ramo morto `live is AssistantState.Idle` con `live == null && revealSawBusy` (tracciando `revealSawBusy` quando `live?.isBusy == true` dopo `revealTurn`).
3. Rilanciare `:feature-assistant:testDebugUnitTest --rerun` e ricostruire gli APK firmati `debug` e `prova` sul nuovo commit prima di avviare il collaudo sul Tab S9 e sull'emulatore.
