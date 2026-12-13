# Verbale di verifica 1 — PampAI `F12.pampai.6b3` (Tappe 1–4 sulla R36)

- **Ruolo:** Critico Indipendente 2 (Gemini 4 Neon xhigh)
- **Worktree:** `D:\t3-worktrees\pampai\f12-6b3`
- **Commit verificato:** `9270b50ff7c207d45aa29219d1a2e78a75b66e43` (delta `5e16433..9270b50`, 33 file incluso `docs/piano-4.0/F6b3-report.md`; 5 commit: `51be565` Tappa 1, `a3e9319` Tappa 2, `1686845` Tappa 3, `c6c9af0` Tappa 4, `9270b50` report)
- **Modalità verifica:** sola lettura sui sorgenti, test, schemi e artefatti XML esistenti · **Gradle NV · dispositivo NV**
- **Riferimenti:** `docs/piano-4.0/F6b3-brief.md`, `docs/piano-4.0/F6b3-report.md`, regole `fluid-engine` (`SKILL.md`, `references/regole.md`)
- **Verdetto finale:** **`CORREZIONI PRIMA DI TAPPA 5`** (0 bloccanti · 4 da correggere · 9 note)

---

## 1. Controlli meccanici e invarianti

| Controllo | Esito | Evidenza sui sorgenti / git |
|---|---|---|
| `git rev-parse HEAD` | OK | `9270b50ff7c207d45aa29219d1a2e78a75b66e43`; worktree pulito prima della stesura di questo verbale |
| `git diff --check 5e16433..9270b50` | OK | Uscita `0`, nessun errore di whitespace o marcatore di conflitto |
| `engine/` fermo a R36 e pulito | OK | `git -C engine rev-parse HEAD` == `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981`, `git -C engine status --short` vuoto, `git submodule status` pulito |
| File bloccati / schema Room v15 invariati | OK | `git diff --name-only 5e16433..9270b50` vuoto su `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, `STATO.md`, `core-assistant/schemas/` (Room resta v15) e tutti gli `AndroidManifest.xml` |
| `AskInput(strictToolExecution = true)` intatto | OK | Presente e intatto in `AssistantEngine.kt:895` (`askInput`) e `AssistantEngine.kt:1683` (`estimateContext`), oltre che in `AssistExecutor.kt:391` |
| Divieti DC-3 e DC-4 | OK | Nessun pollice (`ThumbUp`/`ThumbDown`, valutazione su/giù) né «Pensa di più» nel delta |
| Lunghezza nomi nuovi `@Test` (< 50 caratteri) | OK | Tutti i 34 `@Test` aggiunti o rinominati nel delta sono ≤ 39 caratteri |
| Regole `fluid-engine` | OK | Nessun `RoundedCornerShape`, nessun `Color(0x...)` hardcoded, nessuna animazione `tween`/`spring`/`keyframes` fuori `FluidMotion`, nessun `fontSize` manuale nel codice di produzione aggiunto; uso coerente di `FluidCard`, `FluidChip`, `FluidButton`, `FluidGlassSheet`, `FluidToggleRow`, `FluidScreen(contentMaxWidth = ChatReadingWidth)` e `Modifier.fluidReadingWidth` |
| Perimetro file | OK | Nessuna modifica a `ChatComposer`, `AssistantComposer`, `ComposerPopover`, `PlusMenu`, `ContextRing` né alla navigazione; nessun chiamante residuo della rimossa `Greetings.suggestions` |

---

## 2. Confronto punto per punto con brief e report (Tappe 1–4)

### 2.1 Tappa 1 (§ 7 — note aperte)

- **`originSpoken` e `ChatOriginRow` (`ChatRoute.kt:679-782`):**
  - `originSpoken(temporary, fork)` non include più il titolo della conversazione (`"Temporanea"`, `"Continuata da «…»"`, `"Temporanea, continuata da «…»"`), evitando la doppia lettura con il titolo in linea della barra; quando `fork?.deleted == true` accoda `ORIGIN_DELETED` (`"La chat di partenza è stata cancellata."`), allineato a `branchButtonLabel`.
  - Ordine dei modificatori su `ChatOriginRow`: `.clip(...)` → `.testTag(CHAT_ORIGIN_ROW_TAG)` → `.clearAndSetSemantics { contentDescription = spoken; heading(); if (onOpen != null) { role = Role.Button; onClick(label = ORIGIN_OPEN_LABEL) { onOpen(); true } } }` → `.then(if (onOpen != null) Modifier.fluidPressable(...) else Modifier)` → `.heightIn(min = 48.dp)`. L'ordine garantisce che il `testTag` sopravviva a `clearAndSetSemantics`, che la semantica dei figli (`Text`) e del `fluidPressable` interno non duplichi il testo né lasci un click anonimo, e che `Role.Button` + `onClickLabel` siano presenti solo quando cliccabile.
  - `InlineTextContent` (N-2, `ChatRoute.kt:726-751`): il segno (ramo o occhio) è `Placeholder(width = 1.7.em, height = 1.2.em, TextCenter)` con `Icon` ancorata a `CenterStart` in `aspectRatio(1f)`. Scala in `em` con il testo grande e segue il primo carattere anche quando la riga va a capo su 2 righe. *(Vedi Nota N-3 per il commento 12 sp vs 13 sp effettivi di `labelMedium`.)*
- **`ChatViewModel.readAloud` (`ChatViewModel.kt:1277-1280`):**
  - Passa `AriaCopy.of(message)` a `runtime.readAloud(...)`. Su risposte `DONE` restituisce `message.text`; su risposte fermate, fallite o rimaste aperte pulisce marcatori `[[…]]` e tag troncati (es. `[[segue:Fa`), impedendo la lettura ad alta voce del marcatore parziale. Verificato da `ReadAloudTest`.
- **`BELOW_OUTDENT` (`ChatMessages.kt:232-244, 270`):**
  - `BELOW_OUTDENT = ((48 - 18) / 2).dp` (= `15.dp`), applicato con `Modifier.offset(x = BELOW_OUTDENT)` alla `Row` in `below` di `UserBubble`. `Modifier.offset(x = ...)` rispetta `LayoutDirection` (specchiato automaticamente in RTL). Il bersaglio della `FluidSmallAction` rimane 48 dp; con `horizontalPadding = 24.dp` della `FluidScreen` restano 9 dp di margine fino al bordo schermo, senza taglio né overflow. Verificato in LTR e RTL da `ChatBubblesTest`.

### 2.2 Tappa 2 (§§ 4, 6 — pagina vuota C6, colonna 600 dp O3, D8)

- **`Greetings.kt:13-126`:**
  - `general(band)` espone i 2 spunti per ognuna delle 5 fasce orarie (`MATTINA`, `MEZZOGIORNO`, `POMERIGGIO`, `SERA`, `NOTTE`), senza meteo tra i generali.
  - `APP_SUGGESTIONS` rispetta esattamente l'ordine dei domini del brief § 4 (`meteo`, `cv`, `bus`, `mail`, `fy`, `notes`, `archive`) con fallback `NO_APPS_SUGGESTION = "Che tempo fa oggi?"`.
  - `lines(Band.NOTTE)` sostituisce «Ancora sveglio?» con `"Ancora in piedi? Dimmi pure."`.
  - `emptyPage` restituisce 3 spunti senza ultima chat, 4 con `hasLastChat = true` (`EmptySuggestion.ResumeLast` sempre in fondo, etichetta `"Riprendi l'ultima chat"`).
- **`ChatViewModel.lastChatId` e `ChatEmptyPage` / `resumeTarget` (`ChatViewModel.kt:295-304`, `ChatRoute.kt:521-529, 631-652`):**
  - `lastChatId` usa `conversations.observeConversations().map { list -> list.maxByOrNull { it.updatedAtMillis }?.id }.distinctUntilChanged().stateIn(..., SharingStarted.WhileSubscribed(5_000), null)`: sceglie correttamente la più recente per `updatedAtMillis` e non la prima fissata in cima a `observeAll`.
  - `lastChatId` e `connectedDomains` sono raccolti (`collectAsStateWithLifecycle`) **solo** dentro `ChatEmptyPage`, che esiste nella `LazyColumn` solo quando `state.messages.isEmpty() && state.live == null && state.queued.isEmpty()`.
  - `resumeTarget(last, open, temporary)` nasconde «Riprendi l'ultima chat» senza chat salvate, in chat temporanea o quando l'ultima chat è quella già aperta. Nessun titolo né ricordo arriva mai a `ChatEmptyPage` o `EmptyGreeting`. *(Vedi però il rilievo **DC-4** sulla prova vacua in `EmptyPageTest.noMemoriesNorTitlesOnEmptyPage`, e **Nota N-1** su `initialValue = emptyList()` di `connectedDomains`.)*
- **`ChatReadingWidth = 600.dp` (`ChatRoute.kt:431, 477, 625`):**
  - Passato a `FluidScreen(contentMaxWidth = ChatReadingWidth)` e applicato con `.fluidReadingWidth(ChatReadingWidth)` al `Box` del `Composer` in `overlay`.
  - L'ordine dei modificatori sull'overlay (`align(BottomCenter)` → `navigationBarsPadding()` → `imePadding()` → `padding(bottom = bottomInset)` → `onSizeChanged` → `onGloballyPositioned` → `fluidReadingWidth(ChatReadingWidth)` → `ariaBottomClearance()` → `padding(horizontal = 12.dp, vertical = 8.dp)`) è sicuro: `composerHeight` e `composerTop` misurano correttamente l'ingombro verticale reale, `imePadding` e `extraBottomPadding` non risultano compromessi, e su telefono (`411 dp < 600 dp`) il vincolo è un no-op. *(Vedi **Nota N-2** sui 576 dp della capsula rispetto ai 600 dp del testo su tablet.)*
- **`suggestionCapsule` (D8, `ChatMessages.kt:253-261`):**
  - Il modificatore misura `natural = measurable.minIntrinsicHeight(constraints.maxWidth)` e lo confronta con `oneLine + 1` (`oneLine = maxOf(line, FluidGlassSize.Compact.buttonHeight, 48.dp).roundToPx()`). Non ha rischi di ricorsione o crash di misura (usa `minIntrinsicHeight` standard e una sola `measure`).
  - **Tuttavia presenta un difetto reale a testo 100%–115% quando un suggerimento lungo va su 2 righe** (es. `"Cosa ho ascoltato di più questa settimana?"` su telefono stretto): il pavimento `48.dp` di `fluidTouchTarget` maschera l'andata a capo lasciando **0 dp di respiro verticale** nella capsula di vetro visibile. Dettagli in **DC-3**.

### 2.3 Tappa 3 (§§ 3.1–3.4, 3.7 — `FollowUpPolicy`, prompt, DB, impostazioni, tutto spento con `AVAILABLE = false`)

- **`FollowUpPolicy` (`FollowUps.kt:24-136`):**
  - `AVAILABLE = false`, `FOLLOW_UP_ID = "segue"`, `MAX_CHARS = 60`, `COUNT = 3`, `MIN = 2`.
  - `beforeTurn(enabled, surface, mode, available)` dipende **esclusivamente** dai fatti stabili per la conversazione (`available && enabled && surface == Surface.APP && mode == AskMode.TEXT`). Allegati, blocco, condivisione, letture esterne o turno privato non entrano mai nel prompt di sistema (zero invalidazione della cache del fornitore).
  - `afterTurn(before, facts)` verifica tutte le esclusioni della tabella § 3.1 (`done`, `!locked`, `!externalReads`, `!attachments`, `!shareUnconfirmed`, `!fromExternalApp`, `!privateTurn`).
  - `readsExternal(toolContext, result)` in `AssistantEngine.kt:1010-1013` è estratto esattamente dalla logica C11 esistente (`toolContext.traces`, `result.toolsUsed`, `result.log.tools` su `MemoryProvenance.readsExternal`), coprendo web, schermo, notifiche, messaggi, email, app collegate e lettori esterni senza duplicare liste.
  - `clean(followUps, question, appNames)` copre ogni regola del § 3.2: filtro `id == "segue"`, trim e non-vuoto, limite a 60 code point (`codePointCount`), rifiuto di caratteri di controllo/formato/invisibili/separatori di riga (`CONTROL`, `FORMAT`, `LINE_SEPARATOR`, `PARAGRAPH_SEPARATOR`), rifiuto di `://`, `www.`, `@` e domini (`.it|.com|.org|.net|.io|.app|.dev|.eu|.info`), rifiuto di `[[` e `]]`, filtro nomi app (`appNames` + `PROPER_APP_NAMES`) come parole intere case- e accent-insensitive (senza bloccare parole comuni come «meteo» o «musica»), esclusione della domanda appena fatta e deduplicazione case/spazi-insensitive, tetto a 3 e soglia minima a 2 (`< 2` → lista vuota).
- **`PromptBuilder.kt:87-90, 134` e `AssistantEngine.kt:800, 1021-1022, 1664`:**
  - `FOLLOW_UPS_LINE` è emessa solo quando `p.followUps && p.mode == AskMode.TEXT && p.surface == Surface.APP`.
  - Con `FollowUpPolicy.AVAILABLE == false`, `followUpsBefore(...)` fa corto-circuito subito senza nemmeno chiamare `pampaiSettings.current()` (quindi né `prepareAsk` né `estimateContext` cambiano il comportamento sulla R36), e `PromptBuilder.buildSystem` produce output identico byte per byte ai file `sistema-base-TEXT.txt` e `sistema-base-VOICE.txt`.
  - Il codice nuovo in `AssistantEngine.kt` è confinato nelle due funzioni corte `readsExternal` e `followUpsBefore` (nessuna crescita del corpo dei metodi lunghi, dex guard rispettata).
  - `AriaChips.accepts` (`core-assistant/.../prompt/AriaChips.kt`) accetta solo `apri`, `impostazioni`, `chiave`, `azione`: **non** accetta `segue` (E-6 intatto).
- **`ConversationsRepository.kt:238-252, 507, 1491-1515`:**
  - `complete(messageId, text, chips, followUps = emptyList())` persiste `chips + followUps` nella colonna `chipsJson` già esistente (Room v15 invariato).
  - `toModel` separa `chips = actionChips(chipsJson)` (tutti tranne `segue`) e `followUps = followUpChips(chipsJson)` (solo `segue`).
  - `pathExchanges` usa `actionChips(it.chipsJson)` e `Exchange.messages` non include mai i `segue`: i suggerimenti di seguito non rientrano mai nella storia inviata al modello. Retrocompatibilità con righe v15 esistenti (con `chipsJson` nullo, vuoto o con soli chip d'azione) verificata.
- **`PampaiSettingsStore.kt:90, 131-137, 170, 189`, `AssistantSettingsItems.kt:274-291`, `SettingsDirectory.kt:127-128`:**
  - Chiave DataStore `follow_up_suggestions`: assente = `true`; `setFollowUps(true)` rimuove la chiave (`remove(Keys.FollowUps)`), `setFollowUps(false)` scrive `false`; `suggestions_seen` resta intatto e indipendente.
  - `FollowUpsToggle` non compone nulla se `available == false`; `SettingsDirectory` include `FOLLOW_UPS_WORDS` nell'indice di ricerca solo se `followUpsAvailable == true`. Entrambi hanno default `FollowUpPolicy.AVAILABLE` (`false`), quindi invisibili sulla R36.

### 2.4 Tappa 4 (§ 5, § 10.1 — ordine sotto la risposta e copioni)

- **`ChatMessages.kt:439, 447-492` e `AnswerChipRow.kt:41-134`:**
  - Ordine esatto nella `Column` dello slot `actions` di `FluidAssistantBubble`: `RegenerateTalkBackAnchor` → `ToolResultCards` → `FailureActionRow` (se fallita) → `AnswerActionRow` (dentro `if (settled)`) → `AnswerCard` → `AnswerChipRow`.
  - I chip non vengono più passati alla bolla dell'engine (`chips = emptyList()` a `ChatMessages.kt:439`); l'intero slot `actions` resta comandato dal `settled` di `FluidAssistantBubble` (dissolvenza a risposta finita, non visibile in streaming).
  - `AnswerCard` garantisce al più una card: `notices.size >= 2` → `MemoryChangesCard`, `notices.size == 1` → `MemoryNoticeCards`, `notices.isEmpty()` → `tip?.invoke()` (mutua esclusione tra ricordi e consiglio modello rispettata).
  - `MemoryChangesCard` usa `"N cambi"` / `"N cambi · M da confermare"` + pulsante `"Vedi"` + `FluidGlassSheet` (`FluidGlassModalPortal` con `FluidGlassModalPresentation.Sheet`), contenente `MemoryNoticeCards`.
  - **Due difetti concreti individuati in `MemoryChangesCard`:**
    1. toccare una card dentro il foglio (`onOpen`) naviga a `Routes.Memory` **senza chiudere il `FluidGlassSheet`**, che resta aperto sopra la schermata «Ricordi» (**DC-1**);
    2. la `FluidCard` non dichiara alcun confine semantico (`mergeDescendants`), quindi nell'albero unito di TalkBack il testo `"N cambi · ..."` viene fuso nella bolla cliccabile di `AssistantMessage` lasciando `"Vedi"` isolato senza contesto (**DC-2**).
- **`ScriptedProvider.kt:11-26, 263-286`:**
  - Aggiunti `SEGUITI("seguiti")`, `SEGUITI_LETTURA("seguiti_lettura")`, `LENTO("lento")`.
  - `FOLLOW_UPS_TEXT` rispetta § 10.1: paragrafo iniziale, blocco codice con `[[segue:Dentro il codice]]`, paragrafo con `[[segue:Nel mezzo]]` a metà frase, paragrafo finale, `[[apri:Meteo]]`, 3 suggerimenti validi e 1 oltre i 60 caratteri, zero link.
  - `SEGUITI_LETTURA` invoca prima `EXTERNAL_READ_TOOL = "app_collegate"` (presente in `MemoryProvenance.readsExternal`), poi risponde con `FOLLOW_UPS_TEXT`.
  - `LENTO` invia `LONG_TEXT` a 12 caratteri ogni 60 ms (`SLOW_PIECE_MILLIS = 60L`).
  - `CopioneReceiver` e `CopioneAi` smistano dinamicamente su `Copione.entries`, quindi i nuovi valori sono già instradati senza ritocchi.

---

## 3. Qualità delle prove e analisi dell'instabilità segnalata

### 3.1 Qualità dei nuovi test

In generale la copertura introdotta nelle Tappe 1–4 è **sostanziale e non cosmetica**:
- **`FollowUpsTest`**, **`FollowUpsStoreTest`**, **`FollowUpsEngineTest`**, **`PromptBuilderTest`**, **`ConversationsTreeRepositoryTest`**, **`CopioneSeguitiTest`**, **`GreetingsTest`**, **`ReadAloudTest`**, **`ReadingWidthTest`**, **`FollowUpSettingsTest`**, **`NewChatFromHereTest`**, **`ChatBubblesTest`**, **`LargeTextFixesTest`**: esercitano il codice reale con asserzioni mirate sui casi di bordo (codici Unicode invisibili, domini, nomi app accentati, byte-equality dei prompt `TEXT`/`VOICE`, `chipsJson` misto, `pathExchanges` privo di `segue`, RTL `BELOW_OUTDENT`, colonna 600 dp vs 411 dp, `InlineTextContent` al 200%, ordine `TalkBack` di `ChatOriginRow`).
- **Tre lacune reali nelle prove UI:**
  1. **`EmptyPageTest.noMemoriesNorTitlesOnEmptyPage` (`EmptyPageTest.kt:145-152`):** la verifica sull'assenza del ricordo `"Luca"` è **vacua** perché il test configura `observeMemories()` a `MutableStateFlow(null)` senza mai inserire alcun ricordo con `"Luca"` (vedi **DC-4**).
  2. **`AnswerOrderTest.belowAnswerTheOrderIsFixed` (`AnswerOrderTest.kt:124`) e `seeOpensTheSheetWithBothCards` (`:133-147`):** l'ordine TalkBack è verificato solo sull'albero **non unito** (`useUnmergedTree = true`), nascondendo la fusione di `"2 cambi · 1 da confermare"` dentro la bolla della risposta (**DC-2**); e non testa il tocco su una card dentro il foglio per verificare la chiusura del foglio su `onOpen` (**DC-1**).
  3. **`EmptyPageTest.suggestionsWholeAtDoubleText` (`EmptyPageTest.kt:170-200`) e `LargeTextRoundTwoTest.suggestionsBreatheAtDoubleText`:** provano solo `fontScale = 2f` e misurano `chip.size.height` (che include il `fluidTouchTarget` di 48 dp, non la capsula visibile), lasciando scoperto il caso a 2 righe a `fontScale = 1.0f..1.15f` (**DC-3**).

### 3.2 Nessun nesso con l'instabilità di `MemoryClassificationIntegrationTest`

Ho letto integralmente `MemoryClassificationIntegrationTest.kt` e il report XML salvato del fallimento in `D:\pampai-build\f12-6b3\xml-suite-finale\core\TEST-dev.pampa.pampai.core.assistant.research.MemoryClassificationIntegrationTest.xml`.

**Conclusione: le modifiche delle Tappe 1–4 non hanno alcun nesso causale con quel fallimento.**

Evidenza diretta dallo stack trace del fallimento:
- L'eccezione `android.database.sqlite.SQLiteException: Foreign Key Constraints cannot be enabled or disabled while there are transactions in progress` avviene esattamente a **`MemoryClassificationIntegrationTest.kt:289`** sulla chiamata:
  ```kotlin
  sql.setForeignKeyConstraintsEnabled(true)
  ```
- Quel punto del test è **prima** ancora che `e.request(cid)` (riga 294) venga invocato, e dunque prima che qualunque percorso di `AssistantEngine`, `PromptBuilder`, `FollowUpPolicy` o `ConversationsRepository.complete` toccato nelle Tappe 1–4 venga eseguito.
- Tutto ciò che gira prima della riga 289 (`Fixture(dbName)`, `seedProfile`, costruttore di `EngineFixture`, `createConversation`, `openHelper.writableDatabase`) tocca codice invariato rispetto a `5e16433`.
- La causa reale è una race preesistente del test stesso su Room in modalità `TRUNCATE`: `seedProfile` e `createConversation` svegliano il refresh asincrono di `InvalidationTracker` sul `queryExecutor` di Room, che apre una transazione sulla stessa connessione SQLite proprio mentre il thread del test chiama `sql.setForeignKeyConstraintsEnabled(true)` sotto carico di build parallela. È legittimo trattarla come instabilità preesistente fuori perimetro `.6b3`, da non nascondere ma non imputabile alle Tappe 1–4.

---

## 4. Elenco dei rilievi

### BLOCCANTI

Nessuno. Tutte le invarianti meccaniche, di sicurezza (`strictToolExecution = true`, `FollowUpPolicy.AVAILABLE = false`, nessun `segue` tra i chip d'azione o in `pathExchanges`, prompt identico byte per byte alla base, Room v15 e `engine/` R36 intatti) sono rispettate.

---

### DA CORREGGERE

#### DC-1 — Il foglio «N cambi · Vedi» resta aperto sopra la pagina «Ricordi» toccando una card
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerChipRow.kt:115-127` (`MemoryChangesCard`), in combinazione con `engine/engine-ai-ui/.../FluidMemoryNoticeCard.kt:95` e `app/.../PampaiRoot.kt:367, 527`.
- **Problema:** dentro `FluidGlassSheet`, `MemoryChangesCard` chiama `MemoryNoticeCards(messageId, notices, onUndo, onAnswer, onOpen)` passando `onOpen` senza prima chiudere il foglio (`open = false`). Toccando una card della memoria (`FluidMemoryNoticeCard` ha `onClick = onOpen`), `PampaiRoot.kt:527` esegue `navController.navigate(Routes.Memory)`. Poiché `FluidGlassModalHost` sta **sopra** `FluidNavHost` (`PampaiRoot.kt:367`) e `FluidPageHost` mantiene composta la destinazione sottostante, il foglio della chat resta bloccato aperto sopra la schermata «Ricordi» (diversamente da `ModelStyleGuideSheet` in `ChatRoute.kt:613`, che fa esplicitamente `styleGuide = false; currentOnOpenModels()`).
- **Correzione:** in `AnswerChipRow.kt:125`, chiudere il foglio prima di aprire «Ricordi»:
  ```kotlin
  MemoryNoticeCards(messageId, notices, onUndo, onAnswer, onOpen = { open = false; onOpen() })
  ```
  Aggiungere una verifica in `AnswerOrderTest.seeOpensTheSheetWithBothCards` che tocchi una card dentro il foglio e controlli sia la chiamata a `onOpenMemory` sia la scomparsa di `MEMORY_CHANGES_SHEET_TAG`.

#### DC-2 — TalkBack fonde «N cambi» nella bolla della risposta lasciando «Vedi» senza contesto (non rilevato dal test)
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerChipRow.kt:103-114` (`MemoryChangesCard`), `ChatMessages.kt:390-405` (`AssistantMessage`), `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerOrderTest.kt:124`.
- **Problema:** `AssistantMessage` applica `combinedClickable(...)` (`mergeDescendants = true`) all'intera `FluidAssistantBubble`. Dentro lo slot `actions`, `ModelTip.kt:63-64` aggiunge esplicitamente `.semantics(mergeDescendants = true) {}` sulla `FluidCard` proprio per isolarla dalla bolla cliccabile, e `FluidMemoryNoticeCard.kt:95` ha `onClick = onOpen` (che crea un confine di merge). `MemoryChangesCard` usa invece `FluidCard(..., glass = false)` **senza** `onClick` né `.semantics(mergeDescendants = true) {}`. Risultato nell'albero semantico **unito** (quello letto da TalkBack): `Text("2 cambi · 1 da confermare")` viene fuso nel nodo della risposta, mentre `FluidButton("Vedi")` resta un pulsante separato annunciato semplicemente come «Vedi» senza dire cosa apre. `AnswerOrderTest.belowAnswerTheOrderIsFixed` non intercetta il difetto perché ispeziona solo `rule.onRoot(useUnmergedTree = true)`.
- **Correzione:** creare un confine semantico sulla card (es. rendere cliccabile l'intera card con `FluidCard(onClick = { open = true }, ...)` oppure aggiungere `.semantics(mergeDescendants = true) {}` sulla card / dare a «Vedi» una descrizione contestuale), e in `AnswerOrderTest` verificare l'ordine TalkBack e i nodi anche sull'albero **unito** (`useUnmergedTree = false`).

#### DC-3 — `suggestionCapsule` (D8) lascia 0 dp di respiro verticale quando un suggerimento va su 2 righe a testo 100%–115%
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatMessages.kt:253-261` (`suggestionCapsule`), in combinazione con `engine/engine-ui/.../FluidGlassControls.kt:177-190, 1376, 1402-1406` e `FluidType.kt:140`.
- **Problema:** `suggestionCapsule` decide se il testo va su più righe controllando `natural > oneLine + 1`, con `oneLine = maxOf(line, FluidGlassSize.Compact.buttonHeight, 48.dp).roundToPx()` e `natural = measurable.minIntrinsicHeight(constraints.maxWidth)`. Tuttavia, in `FluidGlassButton`, il contenuto della capsula visibile (`fluidCapsuleLabelPadding`, `minHeight = 40.dp`, `vertical = 0.dp`) è racchiuso dentro `fluidTouchTarget(press)` che impone `minHeight = 48.dp`. Ne segue che `natural` ha un pavimento di `48.dp`.
  Con `bodyMedium` (`lineHeight = 21.sp`), un suggerimento reale come `"Cosa ho ascoltato di più questa settimana?"` (42 caratteri) va su **2 righe** anche a `fontScale = 1.0f` su schermi stretti (320–411 dp):
  - a `1.0×`: 2 righe = `42 dp` → `natural = 48 dp` → `48 > 48 + 1` è **falso** → `wanted = 21 + 20 = 41 dp` → la capsula visibile misura `max(41, 42) = 42 dp` per `42 dp` di testo (**0 dp** sopra e sotto);
  - a `1.1×`: 2 righe = `46.2 dp` → `natural = 48 dp <= 49` → capsula `46.2 dp` (**0 dp**);
  - a `1.15×` (`density = 3`): 2 righe = `48.3 dp` (`145 px`) contro `oneLine + 1 = 145 px` → `145 > 145` ancora **falso** → capsula `48.3 dp` (**0 dp**).
  `EmptyPageTest.suggestionsWholeAtDoubleText` e `LargeTextRoundTwoTest.suggestionsBreatheAtDoubleText` provano solo `fontScale = 2f` (dove 2 righe = `84 dp > 48 dp`) e calcolano lo spazio usando `chip.size.height` (il bersaglio esterno da 48 dp, non la capsula di vetro).
- **Correzione:** rilevare l'andata a capo senza farsi schermare dal pavimento `48.dp` di `fluidTouchTarget` (per esempio calcolando l'altezza effettiva del paragrafo su più righe con `TextMeasurer` sul vincolo disponibile, o confrontando `measurable.maxIntrinsicWidth(Constraints.Infinity) > constraints.maxWidth` e ricavando `textHeight + breath`), e aggiungere in `EmptyPageTest` una verifica a `fontScale = 1.0f` / `1.15f` su `w320dp` con `"Cosa ho ascoltato di più questa settimana?"` controllando che la capsula cresciuta sia almeno `layout.size.height + 16.dp`.

#### DC-4 — Prova vacua sui ricordi in `EmptyPageTest.noMemoriesNorTitlesOnEmptyPage` (§ 9.2.3)
- **Dove:** `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/EmptyPageTest.kt:145-152`.
- **Problema:** il brief § 9.2.3 e il KDoc del test richiedono: *«con un ricordo «si chiama Luca» e una chat intitolata «Titolo di prova segreto», l'albero della pagina vuota non li contiene»*. Alla riga 147 il test fa invece `every { f.memory.observeMemories() } returns MutableStateFlow(null)`: nessun ricordo con `"si chiama Luca"` viene mai popolato né in `observeMemories()` né in `list()`. La verifica sui titoli di chat è reale (vengono da `saved`), ma quella su `"Luca"` passa banalmente perché `"Luca"` non esiste da nessuna parte nel fixture.
- **Correzione:** popolare `f.memory.observeMemories()` (e `coEvery { f.memory.list() }`) con un vero ricordo contenente `"si chiama Luca"`, in modo che la prova verifichi davvero che `ChatEmptyPage` non legga né mostri i ricordi.

---

### NOTE (non bloccanti)

- **N-1 (`ChatViewModel.kt:301-304`, `connectedDomains`):** `stateIn(..., emptyList())` emette un fotogramma iniziale con lista vuota anche quando `registryHolder.catalog.value` contiene già le app collegate, causando un lampo iniziale su `"Che tempo fa oggi?"` seguito dallo scambio verso lo spunto dell'app collegata. Inizializzare `initialValue = registryHolder.catalog.value.rawSets.map { it.catalog.domain }` elimina lo scatto.
- **N-2 (`ChatRoute.kt:477`, colonna 600 dp O3 su tablet):** `.fluidReadingWidth(ChatReadingWidth)` seguito da `.padding(horizontal = 12.dp)` porta la capsula del campo a `576 dp` (`352..928 dp` su `1280 dp`) dentro la colonna di testo da `600 dp` (`340..940 dp`). L'implementazione segue letteralmente il § 6 del brief ed è già documentata nel report (§ 3.2, § 12) per la verifica visiva sul Tab S9 in Tappa 7.
- **N-3 (`ChatRoute.kt:735, 755`, `ChatOriginRow`):** il commento alla riga 735 indica `labelMedium, 12 sp`, mentre in `FluidType.kt:145` `labelMedium` è `13 sp` (1.2 em = 15.6 dp, 1.7 em = 22.1 dp: proporzioni comunque pulite). Inoltre `.clip(...)` precede `.fluidPressable(...)` (ereditato dalla base; `fluidPressable` è comunque `yielding`, e la riga sarà rimossa su R38 con P-82).
- **N-4 (`ChatMessages.kt:253-261`, `suggestionCapsule`, caso limite 3 → 2 righe):** poiché `fluidCapsuleLabelPadding` riduce il rientro orizzontale al crescere dell'altezza della capsula (`d/dH < 0`), un testo proprio sul filo tra 2 e 3 righe può diventare di 2 righe quando `minHeight` viene alzato di `20.dp`, lasciando la capsula un po' più alta del necessario (mai tagliata né in overflow, solo extra margine).
- **N-5 (`PromptBuilder.kt:87-89`, accenti in `FOLLOW_UPS_LINE`):** `FOLLOW_UPS_LINE` usa accenti tipografici (`è`, `più`, `né`) in linea col brief § 3.3, mentre il resto di `buildSystem` usa apostrofi ASCII (`e'`, `piu'`, `ne'`). Già segnalato nel report § 3.3 / § 12.
- **N-6 (`AssistantEngine.kt:800, 814, 1021-1022`, promemoria per Tappa 8):** sulla R36 `FollowUpPolicy.AVAILABLE` impedisce la lettura di `pampaiSettings.current()`. Quando in Tappa 8 `AVAILABLE` diventerà `true`: (a) in `prepareAsk` conviene spostare `val pampai = pampaiSettings.current()` sopra `PromptContext` per evitare una doppia lettura su DataStore; (b) in `estimateContext` verificare che i test con mock di `pampaiSettings` rispondano a `current()`.
- **N-7 (`ConversationsRepository.kt:1496, 1505` e `FollowUps.kt:129, 132, 135`):** `MessageEntity.toModel` decodifica `chipsJson` due volte (`actionChips` e `followUpChips`); si può fare una singola `decodeChips(chipsJson).partition { ... }`. In `FollowUps.kt` le `Regex` dentro `words`, `plain` e `foldAccents` sono istanziate a ogni chiamata (costo trascurabile su ≤ 3 chip, ma estraibili a `private val` come `ADDRESS`).
- **N-8 (`ScriptedProvider.kt:279`):** piccolo dettaglio cosmetico: `"a meta' frase"` con apostrofo ASCII accanto a `"più"`, `"è"`, `"perché"` con accenti alle righe 284–285. Contenuto e assenza di link pienamente conformi al § 10.1.
- **N-9 (commit `9270b50`):** il commit del report `docs/piano-4.0/F6b3-report.md` non ha la riga `Co-Authored-By` presente nei quattro commit di codice delle Tappe 1–4 (solo nota formale).

---

## 5. Verdetto finale

**`CORREZIONI PRIMA DI TAPPA 5`**

Il lavoro delle Tappe 1–4 è complessivamente pulito, ben strutturato, fedele alle invarianti della R36 e privo di bloccanti architetturali o di sicurezza. Prima di procedere alla Tappa 5 (e soprattutto prima di un eventuale taglio intermedio `.6b3-a` su `main`), vanno chiusi i **4 rilievi DA CORREGGERE** (**DC-1** chiusura foglio su `onOpen`, **DC-2** semantica TalkBack di `MemoryChangesCard` + test su albero unito, **DC-3** respiro verticale `suggestionCapsule` su 2 righe a 100%–115%, **DC-4** test reale sui ricordi in `EmptyPageTest.noMemoriesNorTitlesOnEmptyPage`).
