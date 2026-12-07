# F12.pampai.3 · Report finale delle correzioni R1–R12 (giro 2)

- **Worktree:** `D:\t3-worktrees\pampai\f12-3`
- **Ramo:** `f12/3-memoria`
- **Base:** `429ead8`
- **Ultimo commit di codice verificato dalla suite:** `a19e733` (`2026-12-07T07:10:06Z`)
- **Build root:** `D:/pampai-build/f12-3`

---

## Sintesi

Tutti i 12 rilievi del giro finale (**R1–R12**) consolidati in `docs/piano-4.0/F3-correzioni-2.md` sono stati coperti prima con **39 test rossi** sulla base `429ead8` (committati separatamente in `86f0b3a`), quindi risolti con fix mirati (`7ce9aa8`, più correzione dell'harness dei test in `a19e733`) e verificati **verdi** con la suite completa obbligatoria (`829/829` test su `125` XML, `0` fallite, `0` errori, `0` saltate, `0` XML stale), build `assembleDebug`, build `assembleProva` (R8 + `lintVitalProva`), `processReleaseManifest`, firma `apksigner` v3 su entrambi gli APK e `engine-doctor.ps1`.

- **`engine/` e `engine.properties`:** intatti (`git diff 429ead8 -- engine engine.properties` vuoto, `engine-doctor.ps1` verde).
- **Schema Room v8:** intatto (`PAMPAI_DB_VERSION = 8`, `8.json` byte-identico, nessuna colonna/tabella aggiunta sulle `@Entity`).
- **Nessun `git push`, nessuna pubblicazione su store.**

---

## Tabella R1–R12 (rosso prima → fix → verde dopo)

| ID | Problema | Test rossi sulla base `429ead8` (`86f0b3a`) | Fix implementato e file principali (`7ce9aa8`, `a19e733`) | Esito su `a19e733` |
|---|---|---|---|---|
| **R1** | Escludere un ricordo di chat normale (`cibo.dieta`, ecc.) con `grantId = null` scriveva in `aria_exclusions` bloccando tutte le letture ClasseViva/Fluidify (`ExclusionScopes.blocksRead`). | `MemoryR2VaultTest.r1ChatExcludeKeepsResearchAllowed` (**ROSSO**) | `MemoryRoomSync.excludedInResearch` e `excludeAskInResearch` scrivono in `aria_exclusions` solo per chiavi riconosciute da `ExclusionScopes.family(field) != null`, con `grant`/`record` espliciti, oppure scoped per singolo `grant` dalle prove collegate (mai chiavi puramente di chat con `grantId = null`). Aggiornato anche `includedInResearch`. File: `MemoryRoomSync.kt`. | **VERDE** (1/1) |
| **R2** | Coerenza `aria_profile` ↔ `AiMemoryBook` su `OutcomeUpdated`, `undo`, correzione di `USER_STATEMENT`, filtro `promptBlockWithout`, `PENDING` in Profilo e su `exclude`, doppio titolo «Da sapere». | `MemoryR2VaultTest`: `r2UpdateUndoSyncsProfile`, `r2UpdateNoOldResurrection`, `r2CorrectUserStmtSupersedes`, `r2ExcludeCleansPendingProfile`; `MemoryR2EngineTest`: `r2EnginePromptHidesUndoneUpdate`, `r2EnginePromptHidesOldUserStmt`; `MemoryR2UiTest`: `r2ProfileHidesPendingAndTitle` (7 **ROSSI**) | Su `OutcomeUpdated` (`rememberResearch`/`answer`), `MemoryRoomSync.supersedeOtherActive` marca `SUPERSEDED` i vecchi `ACTIVE` dello stesso campo prima di attivare il nuovo. In `MemoryRepository.undo`, rileva anche i revert a parità di `id` e chiama `MemoryRoomSync.reverted` (dimentica la versione annullata e riattiva il `SUPERSEDED` precedente via query `DurableDao.reactivateSuperseded`, senza toccare lo schema). `supersededInResearch` copre anche `USER_STATEMENT`. `AssistantEngine` filtra `promptBlockWithout` contro il book vivo quando `memory.bookReady()`. `MemoryRepository.exclude`/`forget(exclude=true)` chiamano `forgetPendingMatching`. `ProfileRoute` nasconde `PENDING` e usa `title = "Come iniziare"` sulla card di profilo vuoto. File: `DurableEntities.kt`, `MemoryRoomSync.kt`, `MemoryRepository.kt`, `AssistantEngine.kt`, `ProfileRoute.kt`. | **VERDE** (7/7) |
| **R3** | `ResearchProfile.correct` mutava Room prima del book ingoiando errori/limiti; `ResearchProfile.forget` scriveva esclusioni involontarie; `forgetKey` ignorava `Unreadable`. | `MemoryR2VaultTest`: `r3CorrectWriteFailNotSaved`, `r3CorrectLimitNotSaved`, `r3ForgetLeavesFieldLearnable`, `r3ForgetKeyQueuedWhenUnreadable` (4 **ROSSI**) | `ResearchProfile.correct` scrive e verifica l'esito del book prima di aggiornare Room, introducendo `Correction.Failed` (gestito in `ProfileViewModel`) e rollback `memory.undo` se Room fallisce. Aggiunto `DurableFoundation.forgetOnly` usato da `ResearchProfile.forget` (niente esclusione involontaria, mentre `forgetAndExclude` resta esplicito; copy aggiornata in `ProfileRoute`/`ProfileViewModel`). Aggiunto `MemoryIntent.FORGET_KEY` nel journal/sync, instradato da `MemoryRepository.forgetKey` tramite `MemoryVault.withDurableIntent`. File: `ResearchProfile.kt`, `DurableFoundation.kt`, `MemoryJournal.kt`, `MemoryRoomSync.kt`, `MemoryRepository.kt`, `ProfileRoute.kt`, `ProfileViewModel.kt`. | **VERDE** (4/4) |
| **R4** | `prompt`/`memoryFenced` non controllavano `aria_grants`; revoche non scritte nel journal prima del book; `forgetAll`/`forgetFromApp` su `Unreadable` non pulivano Room; `readOnly` passava `archive = null`; `lastTurnSafe` e `keepCached`. | `MemoryR2VaultTest`: `r4RevokeWriteFailStillBlocked`, `r4UnreadableForgetClearsProfile`, `r4ReadOnlyScopesForgetAllArchive`; `MemoryR2EngineTest`: `r4FenceChecksGrantBeforeAndAfter`, `r4SourcedPromptClearsLastSafe`, `r4KeepCachedBranchClearsSafe` (6 **ROSSI**) | `MemoryRepository.prompt` e `verifySourcedLive` verificano che tutti i `grant` delle prove siano `enabled == true` in `aria_grants`. `AssistantEngine` ricontrolla `verifySourcedLive` prima dello stream, durante `memoryFenced`, dopo `orchestrator.ask` e dentro la transazione `turnPrivacy.commit`, bufferizzando l'output quando `sourcedInPrompt` non è vuoto; verifica i grant anche in `resolveSessionMemory`, imposta `turnSafe = false` se `sourcedInPrompt.isNotEmpty()`, e in `keepCached` mantiene `lastTurnSafe` solo se `prev?.leafId == turn.historyLeafId`. Tutte le revoche durevoli (`forgetAll`, `forgetFromApp`, `forgetFromGrant`, `setAppBlocked`, `forgetKey`, `forgetAndBlockApp`) usano `MemoryVault.withDurableIntent` (journal write-ahead + pulizia immediata Room su `Unreadable`). `readOnly` passa `archiveOf(v)`. File: `MemoryRepository.kt`, `MemoryVault.kt`, `MemoryRoomSync.kt`, `AssistantEngine.kt`. | **VERDE** (6/6) |
| **R5** | Gara fra `retryOpen()` e revoche concorrenti sul `MemoryJournal`; journal corrotto trattato come vuoto. | `MemoryR2VaultTest`: `r5RetryOpenRaceWithRevoke`, `r5CorruptJournalFailClosed` (2 **ROSSI**) | `MemoryJournal.load()` fallisce chiuso (lancia eccezione se il file esiste ma è vuoto o corrotto, senza cachare stato vuoto); `readOnly` ripiega chiuso (`emptyList()`). Chiusura gara senza deadlock via `MemoryJournal.addIntentAndReadState` + `drainCheckOrPublish`: `withDurableIntent` scrive l'intento e legge lo stato sotto `journal.mutex`, mentre `openLocked` drena in ciclo tutti gli intenti pendenti e pubblica `Ready` atomicamente sotto lo stesso `journal.mutex`. File: `MemoryJournal.kt`, `MemoryVault.kt`, `MemoryRepository.kt`. | **VERDE** (2/2) |
| **R6** | Sentinella mutante `SENTINEL` contaminava il book vuoto prima della rimozione prefs; `commit() == false` non impostava `BLOCKED_WRITE_FAILED`; doppia `migrateWith` alla prima apertura. | `MemoryR2VaultTest`: `r6LostVaultNoSentinelPoison`, `r6PrefsCommitFalseSetsBlocked`, `r6FirstOpenMigratesOnce` (3 **ROSSI**) | Rimossa `SENTINEL`: rilevamento perdita cassaforte in sola lettura (`hasMigratableRoomData` su `memories`, `aria_profile` `ACTIVE` e `aria_exclusions` mappate), seguito da `remove(...).commit()` prima di ogni scrittura sul book. Qualsiasi `prefs.edit()...commit() == false` imposta `BLOCKED_WRITE_FAILED`. Contatore `preparerRuns` evita la seconda esecuzione di `migrateWith` quando `ensureOpen()` ha appena eseguito il preparatore. File: `MemoryMigrationStartupStep.kt`. | **VERDE** (3/3) |
| **R7** | Difesa archivio sospetto aggirabile chiamando direttamente `vault.ensureOpen()`/`MemoryRepository` o con segni a `7`; preparatore fallito (`write_failed`/`verify_failed`) pubblicava `Ready`. | `MemoryR2VaultTest`: `r7SuspiciousBlocksDirectEnsure`, `r7PreparerWriteFailNotReady` (2 **ROSSI**) | Aggiunto `beforeOpenGuards` su `MemoryVault` eseguito in `openLocked` **prima** di `opener(archive)` (guardiano `ARCHIVE_DEFENSE_GUARD` registrato già nel costruttore `@Inject` di `MemoryVault` tramite `Provider<DatabaseRecovery>` e `Provider<PampaiDatabase>`, senza I/O sul main thread, e collegato da `MemoryMigrationStartupStep`). Rimossa l'esclusione `if (memoriesDone && profileDone)` sulla difesa iniziale. Se il preparatore termina con `BLOCKED_WRITE_FAILED`, `BLOCKED_VERIFY_FAILED`, `BLOCKED_RECOVERY_NOTICE` o `BLOCKED_EMPTY_WITH_BROKEN`, lancia eccezione chiudendo `opened` e lasciando `MemoryVaultState.Unreadable` (preservando `BLOCKED_UNMAPPED_EXCLUSIONS` come `Ready` per Passaggio A + banner Profilo). File: `MemoryVault.kt`, `MemoryMigrationStartupStep.kt`. | **VERDE** (2/2) |
| **R8** | Gemelli deduplicati in `memories` restavano col testo vecchio dopo `correct` e risorgevano dopo `forget`. | `MemoryR2VaultTest.r8CorrectThenForgetDropsTwin` (**ROSSO**) | `MemoryRoomSync.corrected(id, text, previousText)` calcola `oldKey = textKey(original.text)` prima dell'update e aggiorna tutte le righe attive in `memories` con `id == legacy || textKey(it.text) == oldKey`. File: `MemoryRoomSync.kt`, `MemoryRepository.kt`. | **VERDE** (1/1) |
| **R9** | Finestra tra `afterReply` e `book.afterTurn` / `appendMemoryNotices` lasciava ricordi orfani su chat eliminata o cambio ramo; outbox ripreso solo al turno successivo e bloccato dopo errore transitorio. | `MemoryR2EngineTest`: `r9DeleteAfterReplyRollsBack`, `r9BranchAfterReplyRollsBack`, `r9OutboxReplayRetriesOnError`; `MemoryR2UiTest`: `r9ChatLoadReplaysOutbox` (4 **ROSSI**) | `ConversationsRepository.appendMemoryNotices` restituisce `Boolean` e aggiunto `appendMemoryNoticesIfOnActivePath` transazionale. In `AssistantEngine.launchAfterTurn`, se `!outer.isActive`, ramo cambiato o `appendMemoryNoticesIfOnActivePath` torna `false`, esegue rollback immediato nel book (`undo` / `answer(false)`) e pulisce l'outbox. `AssistantEngine.replayOutboxOnce()` è ora `suspend fun` protetto da `Mutex`, chiamato anche da `ChatViewModel.init`, fa rollback se un messaggio è sparito, e imposta `outboxReplayed = true` solo a consegna riuscita. File: `ConversationsRepository.kt`, `AssistantEngine.kt`, `ChatViewModel.kt`. | **VERDE** (4/4) |
| **R10** | Snapshot D4 dell'overlay non chiuso su `onHide`/`onDestroy`; card in chat offriva ancora «Annulla» dopo «Correggi» + riavvio. | `MemoryR2UiTest`: `r10HideAndDestroyCloseSession`, `r10EditedCardDisablesUndo` (2 **ROSSI**) | `SessionController.onHide()` e il nuovo `SessionController.onDestroy()` (chiamato da `PampaiSession.onDestroy()`, con fallback diretto su `engine.closeConversation`) invocano `onSessionClosed`. In `ChatViewModel.MemoryCards.sync`, quando il ricordo vivo esiste ma `current.edited || current.text != persisted.text`, la card è marcata `stale = true` (disabilitando «Annulla»). File: `SessionController.kt`, `PampaiSession.kt`, `ChatViewModel.kt`. | **VERDE** (2/2) |
| **R11** | Rigenerare un messaggio condiviso (`source = "share"`) ripartiva come `"app"`; `draftSource` perso su morte del processo; `startVoice()` non azzerava `draftSource`. | `MemoryR2EngineTest`: `r11RegenerateShareBlocksExtract`; `MemoryR2UiTest`: `r11DraftSourceSurvivesProcess`, `r11StartVoiceResetsDraftSource` (3 **ROSSI**) | Aggiunto `SharedMessageProvenance` in `MemoryProvenance.kt` su `SharedPreferences("pampai_memory_provenance")` (schema Room v8 invariato), pulito in `ConversationsRepository.delete`/`deleteAll`. `AssistantEngine` marca `started.questionId` sui turni `share` non confermati e mantiene `isShareUnconfirmed` su `Anchor.Regenerate` anche dopo riavvio; anche `ChatViewModel.regenerate` imposta `source = "share"`. `ChatViewModel` persiste `draftSource` in `SavedStateHandle` (con costruttore secondario compatibile per i test), `ComposerState.Saver` usa `listSaver` con `[text, source]` sincronizzato in `ChatRoute`, e `startVoice()` azzera `draftSource` all'avvio ascolto. File: `MemoryProvenance.kt`, `ConversationsRepository.kt`, `AssistantEngine.kt`, `ChatComposer.kt`, `ChatRoute.kt`, `ChatViewModel.kt`. | **VERDE** (3/3) |
| **R12** | Blocco app inefficace su inferenze multi-app (`source.app == null`); «Dimentica l'app» in due chiamate separate; igiene test `sectionFor` e `assertNotNull(res.answer)`. | `MemoryR2VaultTest`: `r12MultiAppBlockedPublish`, `r12MultiAppBlockedClosesPending`, `r12MultiAppBlockedRefusesAnswer`, `r12ForgetAndBlockAppExists` (4 **ROSSI**) + igiene in `MemoryVaultFixTest` e `MemoryAfterTurnAndD4Test` | `MemoryRepository.rememberResearch`, `answer(accept = true)` e `MemoryRoomSync.setAppBlocked` controllano tutte le app delle prove (sia dalla mappa `pendingEvidenceApps` sia dal join Room `aria_profile → aria_dependencies → aria_evidence → aria_grants`). Aggiunto `MemoryIntent.FORGET_AND_BLOCK_APP` + `MemoryRepository.forgetAndBlockApp(app)` atomico chiamato da `MemoryViewModel.forgetFromApp`. Aggiunti i controlli diretti su `MemoryVault.sectionFor(...)` in `MemoryVaultFixTest` e `assertNotNull(res.answer)` sui turni 1–6 di `MemoryAfterTurnAndD4Test`. File: `MemoryJournal.kt`, `MemoryRoomSync.kt`, `MemoryRepository.kt`, `MemoryViewModel.kt`, `MemoryVaultFixTest.kt`, `MemoryAfterTurnAndD4Test.kt`. | **VERDE** (4/4 + igiene) |

---

## Risultati reali della suite (parsing diretto di tutti i 125 XML)

Verifica eseguita direttamente su `D:\pampai-build\f12-3\{core-assistant,feature-assistant,app}\test-results\testDebugUnitTest\TEST-*.xml` rispetto al timestamp dell'ultimo commit di codice (`a19e733`, `2026-12-07T07:10:06Z`):

| Modulo | File XML | Test | Fallite | Errori | Saltate | Finestra timestamp XML (UTC) | Stale (≤ `a19e733`) |
|---|---:|---:|---:|---:|---:|---|---:|
| `:core-assistant` | 88 | 618 | 0 | 0 | 0 | `2026-12-07T07:22:08.827Z` – `07:23:30.050Z` | 0 |
| `:feature-assistant` | 28 | 141 | 0 | 0 | 0 | `2026-12-07T07:28:29.413Z` – `07:30:14.925Z` | 0 |
| `:app` | 9 | 70 | 0 | 0 | 0 | `2026-12-07T07:22:14.161Z` – `07:22:27.777Z` | 0 |
| **Totale** | **125** | **829** | **0** | **0** | **0** | **Tutti > `2026-12-07T07:10:06Z`** | **0** |

Dettaglio delle nuove suite R1–R12 (`+39` test rispetto ai `790` del giro 1 `c1f98ff`):
- `core-assistant/.../MemoryR2VaultTest.xml`: **24** test, 0 fallite, 0 errori, 0 saltate (`2026-12-07T07:23:00.468Z`)
- `core-assistant/.../MemoryR2EngineTest.xml`: **9** test, 0 fallite, 0 errori, 0 saltate (`2026-12-07T07:22:23.952Z`)
- `feature-assistant/.../MemoryR2UiTest.xml`: **6** test, 0 fallite, 0 errori, 0 saltate (`2026-12-07T07:30:05.309Z`)

### Lotti `gradle-slots` eseguiti
1. `pampai-f3-r2-red-2` (base `429ead8`): `:core-assistant` 32/33 falliti (1 timeout su `OriginStatement` e 1 falso verde su `correct` poi corretti) + fix compilazione `:feature-assistant`.
2. `pampai-f3-r2-red-4` (base `429ead8`): gli 8 test residui tutti falliti su `AssertionError` (`39/39` rossi confermati su `429ead8`, committati in `86f0b3a`).
3. `pampai-f3-r2-finale-1` (`7ce9aa8`): `:feature-assistant` 141/141 verde, `:core-assistant` 616/618 (2 fallimenti di harness in `MemoryR2EngineTest` e `MemoryAfterTurnAndD4Test`, corretti in `a19e733`).
4. `pampai-f3-r2-finale-2` (`a19e733`): **PASS** (`BUILD SUCCESSFUL` in 5m 37s, exit 0) su `:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest --max-workers=2` (incluse minificazione R8 e `lintVitalProva`).
5. `pampai-f3-r2-feat-rerun` (`a19e733`): **PASS** (`BUILD SUCCESSFUL` in 2m 13s, exit 0) su `:feature-assistant:testDebugUnitTest --rerun --max-workers=2`, eseguito perché in Gradle `--rerun` è per-task e aveva lasciato i 28 XML di `:feature-assistant` col timestamp del giro `finale-1`; dopo questo giro tutti i 125 XML risultano freschi (`staleCount=0`).

---

## Verifica APK e firme (`apksigner` build-tools `37.0.0`)

| APK | Dimensione (byte) | Timestamp UTC | SHA-256 | Esito `apksigner verify --verbose --print-certs` |
|---|---:|---|---|---|
| `D:\pampai-build\f12-3\app\outputs\apk\debug\app-debug.apk` | `123698182` | `2026-12-07T07:24:11.728Z` | `9B37B0C67DB6810BC4879321224D7F1E96C937C212C820278F3A2E437243BB03` | `Verifies` (exit `0`, APK Signature Scheme v3 = `true`, signer `CN=Pampa, O=PampaStore, C=IT`, cert SHA-256 `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`) |
| `D:\pampai-build\f12-3\app\outputs\apk\prova\app-prova.apk` | `17689119` | `2026-12-07T07:26:53.704Z` | `677B33373F056012D9747B15F28C63511C790D43E257D36EB3C0CD4468D32B1B` | `Verifies` (exit `0`, APK Signature Scheme v3 = `true`, signer `CN=Pampa, O=PampaStore, C=IT`, cert SHA-256 `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`) |

---

## Verifiche di integrità

- **`engine-doctor.ps1`:** exit `0` — `Tutto a posto` (`engine.properties` / `ENGINE_VERSION` / `EngineBuild.VERSION` = `4.0.0-dev`, nessuna modifica locale, commit `610f78c`).
- **`git diff 429ead8 -- engine engine.properties core-assistant/schemas`:** `0` righe (vuoto).
- **Schema Room v8:** `PAMPAI_DB_VERSION = 8` (`PampaiDatabase.kt:438`), `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/8.json` byte-identico (SHA-256 `80A057A19B98EB1CFA99C1CD2C9D2EAB2E2C1E55FEBEA22F80DC482E71B8DB55`).

---

## Adeguamenti ai test esistenti e motivazioni

1. **`MemoryDefensesTest.kt`**:
   - In `recoveryNoticeStopsMigrationAndMarks` e `emptyMemoriesAndBrokenFileStopsMigration`, la chiamata diretta a `vault.ensureOpen()` ora **deve** restituire `MemoryVaultState.Unreadable` (non più `Ready`), in accordo con **R7** (nessuna apertura su archivio sospetto da alcun ingresso).
   - In `unreadableVaultFallsBackReadOnlyNoWrites`, `repo.forgetAll()` su `Unreadable` ora pulisce subito Room (`listAll().isEmpty()`) mantenendo `writeCalls == 0, deleteCalls == 0` sul file della cassaforte, in accordo con **R4.3**.
2. **`ResearchConsumerTest.kt`**:
   - `forgetDuringSynthesisRejectsLateCommitAndDeletesEvidence` (riga 213) asseriva la presenza di un'esclusione in `profile.exclusions` (riga 216): aggiornata la chiamata da `profile.forget(...)` a `profile.forgetAndExclude(...)` in accordo con **R3** (separazione tra «Dimentica» non-escludente e «Dimentica ed escludi»).
3. **`MemoryFixUiTest.kt`**:
   - `c12ForgetAppAlsoBlocks` verifica `coVerify { memory.forgetAndBlockApp("dev.prova.app") }` invece delle due chiamate separate, in accordo con **R12**.
4. **`MemoryEngineFixTest.kt`**:
   - `researchFact()` inserisce anche il relativo `SourceGrant("g-prova", ..., enabled = true)` in `aria_grants`, ora verificato obbligatoriamente da **R4**.
5. **`MemoryPromptStubs.kt`**:
   - Aggiunti gli stub `bookReady() = false` e `verifySourcedLive(any()) = true` per i test legacy con mock stretti (`OrdinaryTurnPrivacyTest`, `ResearchAcceptanceTest`).
6. **`MemoryVaultFixTest.kt` e `MemoryAfterTurnAndD4Test.kt` (igiene R12 / Neon P8)**:
   - Aggiunto il controllo diretto su `MemoryVault.sectionFor(...)` in `c5ArchiveSwitchSeparatesIds`.
   - Aggiunto `assertNotNull(... .answer)` ai turni 1–6 di `afterTurnBlockedOnAllGuardsAndExternalApp`: questo ha smascherato e permesso di correggere un bug preesistente nel mock di `MemoryAfterTurnAndD4Test.kt` (`lastArg<suspend () -> Any?>()` leggeva la `Continuation` anziché il blocco `arg(5)`, causando fallimento silenzioso del turno 6).
7. **`EngineHarness.kt` e potenziamento dei test R5/R9/R10/R11/R12**:
   - Aggiunto il parametro opzionale `currentReads` a `EngineHarness.publicTurn` per testare `TurnPrivacy` con evidenze reali in `MemoryR2EngineTest.r2EnginePromptHidesUndoneUpdate`.
   - I 5 test inizialmente basati su controllo di firma/riflessione (`r5CorruptJournalFailClosed`, `r12ForgetAndBlockAppExists`, `r9ChatLoadReplaysOutbox`, `r10HideAndDestroyCloseSession`, `r11DraftSourceSurvivesProcess`) sono stati potenziati in asserzioni comportamentali reali (apertura `MemoryVault` su journal corrotto su disco, `forgetAndBlockApp` su `Ready` e `Unreadable` + `retryOpen`, `ChatViewModel` init → `replayOutboxOnce`, chiamata diretta a `controller.onDestroy()`, round-trip reale su `SavedStateHandle` + `ComposerState.Saver`).

---

## Commit eseguiti su `f12/3-memoria`

1. `86f0b3a` — `F12.pampai.3: prove rosse per le correzioni R1-R12 sulla base 429ead8`
2. `7ce9aa8` — `F12.pampai.3: correzioni finali R1-R12 su memoria, profilo, sessione e chat`
3. `a19e733` — `F12.pampai.3: correggi harness TurnPrivacy nei test di core-assistant`
4. *(questo commit)* — `F12.pampai.3: report finale delle correzioni R1-R12`
