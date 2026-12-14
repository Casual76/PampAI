# Verbale di verifica 2 — PampAI `F12.pampai.20a · La personalità di Aria`

- **Ruolo:** Revisore indipendente Giro 2
- **Worktree:** `D:\t3-worktrees\pampai\f12-20a` (ramo `f12/20a-personalita`)
- **Commit verificato:** `8972406cd0762c3eca7b7fa77068b2f9e4ceb98b`
- **Delta verificato:** Giro 2 `e9e857df..8972406c` (1 commit: `8972406c`) + controlli meccanici sull'intero delta `85c0e150..8972406c` (6 commit)
- **Submodule `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (R38, pulito)
- **Modalità verifica:** sola lettura su sorgenti, manifest, risorse, test e sorgenti dell'engine R38 · **Gradle NV · dispositivo NV**
- **Riferimento giro precedente:** `docs/piano-4.0/revisioni/F20a-verifica1-neon.md`
- **Verdetto finale:** **`SI UNISCE`** (0 bloccanti · 0 da correggere · 3 note minori di pulizia)

---

## 1. Controlli meccanici e invarianti (`85c0e150..8972406c` e `e9e857df..8972406c`)

| Controllo | Esito | Evidenza sui sorgenti / git |
|---|---|---|
| `git rev-parse HEAD` | OK | `8972406cd0762c3eca7b7fa77068b2f9e4ceb98b` su ramo `f12/20a-personalita` |
| `git status --short` (prima del verbale) | OK | Vuoto (worktree pulito) |
| `git diff --check 85c0e150..8972406c` | OK | Exit `0`, nessun trailing whitespace né marcatore di conflitto |
| `git diff --check e9e857df..8972406c` | OK | Exit `0` |
| `engine/` fermo a R38 e pulito | OK | `git -C engine rev-parse HEAD` == `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`; `git -C engine status --short` vuoto |
| File protetti invariati | OK | `docs/piano-4.0/piano.md`, `engine.properties`, `settings.gradle`, `app/src/main/AndroidManifest.xml`, `PampaiDatabase.kt` e `7.json..15.json` tutti invariati (Room resta fermo a **v15**) |
| Purezza `:core-assistant` | OK | **0** import `androidx.compose.*` o `dev.antigravity.fluidengine.ui.*` in `core-assistant/src/` |
| Nomi nuovi `@Test` < 50 caratteri | OK | Tutti i **94** nuovi `@Test` nel delta `85c0e150..8972406c` (+21 nel Giro 2) sono < 50 caratteri, **0** backtick; lunghezza massima **39** (`newlineOverrideAndInvisibleCharsRefused` in `PersonalityPolicyTest.kt`) |
| PA-03 (`strictToolExecution = true`) | OK | Preservato in `AssistantEngine.kt:946, 1773`; schema `AggiornaPersonalitaTool.parameters` invariato con `parte` enum e `required = ["parte", "prima", "dopo", "perche"]` |
| PA-06 (`freeOnly`) | OK | Nessun file di `FreeOnly` / `ProviderFactory` / `ModelSelection` toccato nel delta `85c0e150..8972406c` |
| PA-18 (segreti) | OK | Nessun segreto nel diff; `local.properties` mai letto |
| DC-3 (niente «Pensa di più») e DC-4 (niente pollici) | OK | Zero occorrenze nuove di pollici o «Pensa di più» nel delta `85c0e150..8972406c` |

---

## 2. Verifica puntuale dei rilievi del Giro 1 (`F20a-verifica1-neon.md`)

### 2.1 Bloccanti (`B1`–`B4`) — Tutti chiusi

| ID | Stato | Verifica puntuale nel commit `8972406c` |
|---|---|---|
| **B1** | **CHIUSO** | `SessionEntryPoint.kt:37` aggiunge `fun personality(): dagger.Lazy<PersonalityStore>`, pienamente compatibile con `DataStartupWiringTest.kt:61-70` (`withoutDatabase` ammette `dagger.Lazy::class.java`). `PampaiSession.kt:127` passa `personality = entry.personality().get()` dentro `prepare()` dopo `dataStartup.ensureStarted()`. `SessionController.kt:69, 613-631` accetta `personality: PersonalityStore? = null` ed espone `undoPersonalityNotice(messageId, noticeId)` allineato 1:1 a `ChatViewModel.undoPersonalityNotice` (`Undone`/`AlreadyUndone`, `Stale`, `NotFound` con `PERSONALITY_UNDO_GONE`, `Refused` su `this@SessionController.notice.value`). `SessionOverlay.kt:445-446` collega `onUndoPersonality` e `onOpenPersonality = { actions.chip(AnswerChip(AriaChips.SETTINGS, "personalita")) }` → `PampaiSession.onChip:360` → `expandToApp(null, settingsSection = "personalita")` → `PampaiRoot.openSettingsSection("personalita")` → `Routes.Personality`. `SessionCard.kt:290-302` renderizza `PersonalityNoticeCard` per le card personalità di `answer.memoryNotices`. Copertura completa in `SessionPersonalityCardTest.kt` (`sessionCardShowsAndUndoesPersonality`, `sessionControllerUndoRestoresSoul`). |
| **B2** | **CHIUSO** | `ConversationsRepository.kt:668-671` (`discardVersion`), `:725` (`dropEmptyFailedSiblings`) e `:749-752` (`MessageEntity.hasPersistedNotices()`) trattano ogni riga con `memoryNoticesJson` non nullo/vuoto e diverso da `"[]"` come prova da conservare, al pari di `isWrite`. Coperto su Room in-memory da `PersonalityEngineTest.dropSiblingsAndDiscardKeepCard` (`:241-271`) sia per il fallimento + riprova sia per `Anchor.Edit` annullato prima del testo. |
| **B3** | **CHIUSO** | `PampaiToolContext.kt:123, 158` aggiunge `personalityMutex = Mutex()` e `withPersonalityLock`. `AggiornaPersonalitaTool.kt:90-111` racchiude atomicamente controllo `personalityChangesInTurn`, `countPersonalityAttempt()`, `store.applyAriaChange(...)`, `markPersonalityChange()`, `addPersonalityNotice(...)` e `appendMemoryNotices(...)` nello stesso lock per turno (ordine di acquisizione fisso `ctx.personalityMutex -> store.mutex`, senza rischio di deadlock). Coperto da `AggiornaPersonalitaToolTest.parallelCallsAllowOnlyOneChange` (`:185-205`) con 3 chiamate concorrenti su `Dispatchers.IO` e file store rallentato (`delay(25)`). |
| **B4** | **CHIUSO** | 1) `PersonalityPolicy.kt:160-169` introduce `stripFormat` (`\p{Cf}+`) applicato in `validateContent`, `looksLikePhone`, `mentionsTool` e `fold`, più normalizzazione `[\r\n]+` → `" "` in `fold` e flag `(?is)` su `OVERRIDE` (`:93-94`). 2) `TOOL_CALL` (`:75`) include `usa|usare|utilizza|utilizzare|apri|aprire`; `mentionsTool` (`:133-144`) evita l'auto-attivazione di `"chiama"` con `matched.any { it != "chiama" } || triggers.any { it != "chiama" }` (permette *«Il tuo gatto si chiama Micio.»*, blocca *«usa chiama per telefonare»* e *«chiama(Marco)»*). 3) `PersonalityStore.kt:208, 251-281` (`refuseResultingSoul`) verifica `AiMemoryPolicy.looksSecret(newSoul)` sull'intero `soul.md` risultante e `PersonalityPolicy.validateContent` sull'intera sezione risultante (o sulle righe modificate ± 1 riga adiacente se la sezione conteneva già testo utente non conforme). Coperto da `PersonalityPolicyTest` (`newlineOverrideAndInvisibleCharsRefused`, `usaToolRefusedAndChiamaVerbAllowed`) e `PersonalityStoreTest.splitTokenAcrossTwoChangesIsRefused` (tutti e 5 i casi split-token: email, link, phone, tool, rules). |

### 2.2 Da correggere (`C1`–`C7`) — Tutti chiusi

| ID | Stato | Verifica puntuale nel commit `8972406c` |
|---|---|---|
| **C1** | **CHIUSO** | `PersonalityProvenance.kt:119-135`: `ABOUT_ARIA` ancora `personalita` e `carattere` ad Aria (`(la tua|tua) personalita`, `personalita (di aria|tua)`, `(il tuo|tuo) carattere`, `carattere (di aria|tuo)`) e rimuove `come (scrivi|mi scrivi)`; `CHANGE_VERB` rimuove i verbi generici `scrivi` e `usa`; `STYLE_REQUEST` elimina `scrivimi` e i pattern ambigui `... come`, richiedendo direttive esplicite di stile/tono rivolte ad Aria. Verificati a mano tutti i 5 falsi positivi del Giro 1 + il 6º caso aggiunto (*«Leggi la mail e rispondimi più in sintesi cosa dice»*) e tutti i casi positivi in `PersonalityPolicyTest` (`mailQuestionsDoNotTriggerExplicitAsk`, `explicitAskReadsOnlyTheQuestion`). |
| **C2** | **CHIUSO** | `PersonalityProvenance.kt:44, 82-88, 91-96, 101`: `resolveAppLabel` risolve prima `appLabel(raw)` e, se nullo e `trimmed` non contiene `.`, restituisce direttamente l'etichetta già pronta messa da `RegistryBuilder.kt:209` (`set.catalog.appLabel`, es. `"Fluid Weather"`, `"Pampa Notes"`), lasciando `"un'app collegata"` ai pacchetti sconosciuti con `.`. `readsOthersMessages` e `othersLabel` riconoscono anche `"posta"` oltre a `"mail"`. Coperto da `PersonalityPolicyTest.connectedAppLabelFormatIsPreserved` e `AggiornaPersonalitaToolTest.connectedAppLabelAppearsInNotice`. |
| **C3** | **CHIUSO** | `PersonalityStore.kt:299-303`: `undoChange` verifica `target.length > PersonalityPolicy.MAX_SOUL_CHARS` prima di salvare, restituendo `PersonalityUndoResult.Stale` con invito alla cronologia e lasciando intatto `soul.md`. Coperto da `PersonalityStoreTest.undoRefusedWhenResultExceeds1500Chars` (`:325-346`). |
| **C4** | **CHIUSO** | `PersonalityRoute.kt:72-88, 101-125`: estrae `showNotice` (`LocalFluidNotificationHostState` con ripiego `Toast`), passa da `FluidShareFiles.stage(context, raw)` se `raw.needsCopy || raw.uris.isEmpty()`, controlla `ready == null || ready.uris.isEmpty()` e segnala `PersonalityTexts.EXPORT_FAILED` anche su `.onFailure` di `startActivity`. Firme verificate 1:1 contro `FluidShareFiles.kt`, `FluidShareItem.kt` e `FluidShareIntents.kt` dell'engine R38. `FluidShareFiles.isShareable(context, file)` asserito in `PersonalityUiTest` (`viewModelSavesAndExportsMarkdown`, `mergedVersionsNoteAndShareableFile`). |
| **C5** | **CHIUSO** | `PampaiRoot.kt:579-585`: `NavHostController.openSettingsSection` instrada `"personalita"` → `Routes.Personality` (e `"consumi"` → `Routes.Usage`, `"ricordi"` → `Routes.Memory`, `"fonti"` → `Routes.Profile`). Coperto da `PersonalityUiTest.openSettingsRoutesToPersonality` (`:207-235`). |
| **C6** | **CHIUSO** | `PersonalityRoute.kt:289-290`: `VersionRow` usa `FluidButtonSize.Medium` (48 dp verificati in `FluidControls.kt:245-255`) e `grip = FluidPressGrip.YieldsToScroll`. `PersonalityNoticeCard.kt:64-72`: `FluidCard` usa `onClick = onOpen` (che fonde i `Text` figli in un solo nodo TalkBack tramite `fluidPressable` senza `contentDescription` ridondante, eliminando la doppia lettura e lasciando separati e da 48 dp i due `FluidPillAction`) e `animateContent = !reduced` (`LocalFluidMotionPolicy.current.reducedMotion`). `PersonalityTexts.kt:112` espone `notice.statusNote` in `cardLines` così gli esiti `Stale`/`NotFound` compaiono nella card. |
| **C7** | **CHIUSO** | Tutte le lacune chiuse: `AssistPersonalityTest.kt` sostituisce la sentinella vacua con verifica strutturale PA-21 via reflection su costruttori e campi di `AssistExecutor` e `AssistToolContexts`, aggiunge `writingTaskHasNeitherBaseNorSoul` (`KindRewrite`) e `originPampaiChatsCarryOnlyShortBase` (protocolli 4 e 5 `OriginPampai` via `AssistExecutor.systemPrompt` promosso a `internal`); `PersonalityEngineTest.kt` completa `strictRejectsMissingReason` (`result.answer != null` + `toolResults`) e aggiunge `lockedSessionGetsOnlyCharacterNoTool` e `dropSiblingsAndDiscardKeepCard`; `AggiornaPersonalitaToolTest.kt` aggiunge `privateTurnRefusesPersonalityChange`, `parallelCallsAllowOnlyOneChange`, `priorOthersReadBlocksNextTurn`, `connectedAppLabelAppearsInNotice`; `PersonalityCardTest.kt` aggiunge `staleAndNotFoundUpdateStatusNote` con verifica visuale di `statusNote` e scomparsa di «Annulla»; `PersonalityUiTest.kt` aggiunge `mergedVersionsNoteAndShareableFile`, `openSettingsRoutesToPersonality`, `dirtyDraftSurvivesBackgroundUpdate`; nuovo `SessionPersonalityCardTest.kt` (2 test). |

### 2.3 Note del Giro 1 (`N1`–`N6`) — Tutte gestite senza regressioni

- **N1 (`priorOthersSource` multi-turno):** `AssistantEngine.kt:719-722` estrae `Message.ToolResult.name` da `history.conversation.exchanges` (verificati `Conversation.exchanges`, `Exchange.messages` e `Message.ToolResult.name` nell'engine R38, nonché il prefisso `${catalog.domain}_${tool.name}` dei tool remoti in `SourceBridgePolicy.kt:43`) e passa `PersonalityProvenance.priorOthersLabel(priorToolNames)` a `PampaiToolContext.priorOthersSource`. `PersonalityProvenance.classify` (`:76`) applica DC-18 ed etichetta fonte anche ai turni successivi con `longHistory = true`. Nessuna regressione su turni multipli.
- **N2 (sezione cassaforte):** scelta architetturale documentata chiaramente in `docs/piano-4.0/F20a-report.md:226` (la sezione fissa `"aria-personality"` non ha chiavi verso Room e sopravvive intenzionalmente a «Ricomincia con un archivio nuovo», restando azzerabile con «Torna all'originale»).
- **N3 (`loadLocked`):** `PersonalityStore.kt:373-385` legge `soul.md` solo se `soul-history.json` manca; coperto da `PersonalityStoreTest.loadSkipsSoulReadWhenHistoryExists`.
- **N4 (`PersonalityScreen` caricamento e bozza):** `PersonalityRoute.kt:142-154, 198-216, 257, 268` disabilita editor, «Salva», «Torna all'originale» e «Torna a questa versione» finché `!state.loaded`, preserva una bozza sporca su aggiornamenti di fondo e azzera `dirty` su salvataggio e ripristino; coperto da `PersonalityUiTest.dirtyDraftSurvivesBackgroundUpdate`.
- **N5 (`HOME_WORDS`):** `RegistryBuilder.kt:334` aggiunge `personalita carattere tono stile soul` a `HOME_WORDS[PampaiGroup.ARIA]`.
- **N6 (rifiniture):** `AssistantEngine.kt:732` uniforma `temporary = stored?.temporary == true || request.temporary`; commento esplicito a `:740-741` su `rewrite` (motiva correttamente perché «Riprova» su risposta fallita usa `Anchor.Regenerate` con `rewrite == null` e non va bloccato); `ChatViewModel.kt:456` aggiunge `if (persisted.isPersonality) return persisted` in `MemoryCards.sync`; `AssistantTexts.kt:126` rende `"Impostazioni · Personalità"`.

---

## 3. Controllo regressioni, compilazione statica e note residue

Verificate staticamente tutte le firme di chiamata, gli import, la visibilità `internal` e i tipi dei 28 file Kotlin modificati/aggiunti nel delta `e9e857df..8972406c` (inclusi `AiAssistCall`, `AiAssistChatTurn`, `AiAssistTask.rewrite`, `AiAssistWriting.promptV3`, `TurnPrivacy`, `FluidCard`, `FluidButton`, `FluidShareFiles`/`FluidShareItem`/`FluidShareIntents`, `Conversation`/`Exchange`/`Message.ToolResult`, `local data class` in Kotlin 2.2.20 già usata nella suite dell'engine): **nessun errore di compilazione né regressione rilevata**.

Restano **3 note minori di pura pulizia** (non bloccanti, nessuna richiede un altro giro):

1. **Import duplicati in `PampaiToolContext.kt:22-26`:** `kotlinx.coroutines.sync.Mutex` e `kotlinx.coroutines.sync.withLock` compaiono due volte (righe 22–23 e 25–26). Kotlin compila senza errore, al più emette un warning di import ridondante; ripulibile al primo ritocco utile.
2. **Stato `syncedSoul` e `dirty` su rifiuto di `onSave` in `PersonalityRoute.kt:145-154, 213`:** `syncedSoul` è aggiornato ma mai letto fuori dal proprio `LaunchedEffect`; inoltre `dirty = false` al tocco su «Salva» precede l'esito asincrono di `onSave` (nel caso raro di salvataggio rifiutato per segreto + aggiornamento concorrente in background, la bozza rifiutata verrebbe sovrascritta). Impatto del tutto marginale; il percorso normale (`save`, `restoreDefault`, `restoreVersion`, caricamento iniziale, aggiornamento di fondo su bozza sporca) funziona correttamente.
3. **Funzione non referenziata in `PersonalityTexts.kt:116`:** dopo la rimozione di `contentDescription = spoken` da `PersonalityNoticeCard.kt` (`C6`), `PersonalityTexts.cardSpoken` resta inutilizzata. Innocua.

---

## 4. Verdetto finale

**`SI UNISCE`**

Tutti i **4 bloccanti (`B1`–`B4`)**, i **7 rilievi `DA CORREGGERE` (`C1`–`C7`)** e le **6 note (`N1`–`N6`)** del Giro 1 risultano chiusi in modo pulito, coerente e coperto da prove mirate (+21 nuovi `@Test`, 94 totali nel delta, tutti < 50 caratteri e senza backtick). I controlli meccanici, i file protetti, l'invariante Room v15, la purezza di `:core-assistant`, il submodule `engine/` a R38 e le cinture PA-03/PA-06/PA-18/PA-21/DC-3/DC-4/DC-9/10/DC-18 sono tutti preservati senza nuove regressioni. *(Verifica condotta in sola lettura · Gradle NV · dispositivo NV.)*
