# F12.pampai.3 — Correzioni C1–C14 «La memoria che funziona» · report

Ramo `f12/3-memoria` nel worktree `D:\t3-worktrees\pampai\f12-3`, a partire da `73bb675` (piano `docs/piano-4.0/F3-correzioni.md`).
Engine non toccato (fermo alla R33 del ramo), schema Room fermo alla **v8** (`PAMPAI_DB_VERSION = 8`, `8.json` intatto: solo
nuove `@Query` su tabelle e colonne esistenti), `main` e gli altri worktree non toccati, nessun push, nessun dispositivo o emulatore.
Tutte le build sono passate dalla coda `gradle-slots` dentro il worktree (`--no-daemon --no-watch-fs --max-workers=2`).

## Commit del giro

| Commit | Contenuto |
|---|---|
| `802c424` | **Prove rosse C1–C14** sulla base `73bb675` (`MemoryVaultFixTest`, `ResearchMemoryFixTest`, `MemoryEngineFixTest`, `MemoryFixUiTest`, con `EngineHarness` e `ResearchHarness` che fanno girare motore e ricerca veri su Room in memoria) e l'aggancio di prova `ResearchRunner.afterSynthesisCommit` (di serie vuoto) per la barriera deterministica di C3. |
| `46487ec` | **C1, C3 (coda revoche), C5, C6**: cassaforte durevole, passaggio sicuro, Room allineata (`MemoryJournal`, `MemoryRoomSync`, `MemoryVault`, `MemoryRepository`, `MemoryMigrationStartupStep`, `DatabaseRecovery.persistentHistory`, `DurableDao.settlePending`/`supersedeItem`). |
| `b7223cf` | **C2, C3 (gara pubblicazione/revoca), C12**: una sola verità fra ricerca e memoria (`ResearchRunner`, `ResearchSources.withLiveGrants`, `ResearchProfile`, `TurnPrivacy.promptBlockWithout`). |
| `c370b52` | **C3 (prompt e D4 = B), C4, C7, C8, C9, C11, C13**: il motore (`AssistantEngine`, `MemoryExtractorFactory`, `MemoryProvenance`, `AriaTools`, `ConversationsRepository.isOnActivePath`, `AssistantRuntime.startListening(source)`), fixture C13 e attese deterministiche. |
| `e10fd8a` | **C5 (banner), C9 (overlay), C10, C11 (Condividi e voce), C12 (UI), C14**: `ChatViewModel`, `SessionController`, `PampaiSession`/`SessionEntryPoint`, `MemoryViewModel`, `MemoryRoute`, `ProfileViewModel`, `ProfileRoute`. |
| `310fecb` | Solo prova: `MemoryFixUiTest.c14LabelsResolvedOffMain` confronta il filo (non il principale, nome che comincia con `etichette-prova`) invece del nome esatto, che col debug delle coroutine diventa `etichette-prova @coroutine#N` (rossa nel primo giro finale, vedi sotto). Codice dell'app invariato. |
| (questo) | Questo report. |

## Tabella C1–C14 (prova rossa → correzione → prova verde)

Le prove rosse sono nel commit `802c424`, confermate rosse su `73bb675` con `gradle-slots` (`pampai-f12-3-rosse-2`…`-8`):
**46 rosse** sui difetti reali e **2 controlli verdi** (`ResearchMemoryFixTest.c2AcceptedStaysRetrievable`, e
`MemoryEngineFixTest.c4SecretNeverInExtractor`, verde già sulla base perché l'indice dell'engine scarta i segreti da
`relevant`: resta come guardia della difesa in più dello scudo dell'estrattore).

| ID | Prove rosse su `73bb675` | Correzione | Prove verdi |
|---|---|---|---|
| **C1** | `MemoryVaultFixTest.c1WriteFailDoesNotBlockStartup` | `MemoryMigrationStartupStep`: ogni passaggio (A `memories`, B `aria_profile`, letture/scritture di supporto, segni) gira dentro `guarded {}` che ferma le eccezioni non di cancellazione e pubblica `blockedReason = "write_failed"` senza scrivere segni e senza rilanciare a `DataStartup`; il passaggio si ritenta al giro dopo (anche dal preparatore della cassaforte). | la stessa (verde) + `MemoryDefensesTest`, `MemoryMigrationTest` |
| **C2** | `ResearchMemoryFixTest.c2PendingHiddenEverywhere`, `c2NoHidesFact`, `c2UndoHidesFact`, `c2ForgetHidesFact`, `c2ForgetExcludeHidesFact`, `c2ForgetFieldDropsStatement` (+ controllo `c2AcceptedStaysRetrievable`) | `ResearchRunner`: con la cassaforte pronta i fatti della sintesi nascono `PENDING` in `aria_profile` e passano al book solo tramite `publishResearchToMemory`; `MemoryRepository.rememberResearch` fissa lo stato Room secondo l'esito del book (Remembered/Updated → `ACTIVE`, Pending → resta `PENDING`, Duplicate/Kept → `SUPERSEDED`, NotAllowed/Refused/… → `FORGOTTEN`); «No», «Annulla», «Dimentica», «Dimentica e non imparare più», `exclude` passano da `MemoryRoomSync` (legame per `profile-<id>` **e** per prove/chiave/testo) e aggiornano `aria_profile`/`aria_exclusions`. `ResearchProfile.forget` → `MemoryRepository.forgetKey` (dimentica anche gli `OriginStatement` della chiave, senza esclusione); `ResearchProfile.correct` controlla prima segreto e cassaforte e restituisce `Correction` (`Saved`/`RefusedSecret`/`MemoryUnavailable`) che `ProfileViewModel` mostra. Nel prompt: `TurnPrivacy.promptBlockWithout` toglie dal blocco del profilo i fatti già portati dalla memoria (niente doppio fatto, Opus P12). | le stesse (verdi) + `ProfileViewModelTest.correctionOutcomeIsExplicit` |
| **C3** | `ResearchMemoryFixTest.c3RevokeAfterCommitBlocksPublish`; `MemoryEngineFixTest.c3RevokeBeforeDispatchDropsFact`, `c3RevokeInOpenChatDropsFact`; `MemoryVaultFixTest.c3UnreadableRevokeAppliedOnRetry` | (1) `publishResearchToMemory` gira dentro `ResearchSources.withLiveGrants` (lo stesso lock di `revoke`, con controllo di `enabled`/`version`/`generationProof`) e dentro `withResearchAcceptance(fresh = false)`: una revoca fra commit della sintesi e book scarta tutto. (2) I ricordi con una fonte che entrano nel prompt sono sotto `memoryFenced`: prima di ogni invio (`complete`, `stream`, `beforeDispatch`) devono essere ancora vivi nel book, altrimenti `TurnPrivacyInvalidated` (turno chiuso `privacy_invalidated`). (3) `MemoryJournal` (file atomico in `filesDir`) registra `FORGET_ALL`/`FORGET_APP`/`FORGET_GRANT`/`BLOCK_APP` quando la cassaforte è illeggibile; `MemoryVault` li applica tutti, con i preparatori (passaggio), **prima** di pubblicare `Ready`. (4) D4 = B stretto: via `sessionBookSnapshot`; restano solo i ricordi già mostrati (`SessionMemories.shown`), nella copia viva, oppure dimenticati a mano uno per uno ed erano personali (`MemoryRepository.manuallyForgottenIds`); un'esclusione o «Dimentica tutto» arrivati dopo li tolgono anche da lì. | le stesse (verdi) + `MemoryEngineFixTest.c3ExclusionDropsForgottenInOpenChat` |
| **C4** | `MemoryEngineFixTest.c4SecretNeverInMemoriaElenco` (+ guardia `c4SecretNeverInExtractor`) | `MemoriaElencoTool` toglie i ricordi `looksSecret` e aggiunge «N ricordi nascosti perché sembrano dati sensibili: li vedi nella pagina Memoria»; `MemoryExtractorFactory.ExtractorShield.scrub` sostituisce ogni riga `looksSecret` della richiesta all'estrattore con «[dato sensibile nascosto]»; `MemoryRepository.afterTurn` salta un testo dell'utente che sembra un segreto e annulla una `previousAnswer` segreta. | le stesse (verdi) |
| **C5** | `MemoryVaultFixTest.c5LostVaultReimportsActive`, `c5FreshStartNoOpenNoMark`, `c5DismissedResetStillBlocks`, `c5ArchiveSwitchSeparatesIds`, `c5RetryOpenNeverEmptyReady` | `migrateIfReady` fa `defense()` **prima** di `ensureOpen()`: avviso di `DatabaseRecovery`, `DatabaseRecovery.persistentHistory()` (stato su disco, non lo `StateFlow` chiudibile), `readArchiveState(dir).setAside` e file rotti; con `memories` vuota e storia di recupero/archivio messo da parte non apre né segna. Cassaforte legata all'archivio (`MemoryVault.sectionFor`: `ai-memory` per `pampai.db`, `ai-memory-<archivio>` per un archivio nuovo). Perdita separata della cassaforte: con i segni presenti una sonda `importLegacy` (riga sentinella vuota) dice se il book ha già il passaggio; se no, i segni si tolgono e si rifà l'import di `memories WHERE forgotten = 0`. Verifica vera del passaggio A per ID (`legacy-<id>` o testo normalizzato presente), altrimenti `verify_failed`. `retryOpen` tiene lo stato non-`Ready` finché diario e preparatori non hanno finito. `MemoryRoute` mostra il banner `blockedReason`. | le stesse (verdi) + `MemoryDefensesTest` aggiornata (cassaforte mai aperta su archivio sospetto) |
| **C6** | `MemoryVaultFixTest.c6ForgetRetryAfterRoomFailure`, `c6ForgetAllKeepsRoomAligned`, `c6ForgetExcludeSyncsAllRemoved`, `c6DedupedTwinStaysForgotten`, `c6CorrectUpdatesRoomText` | `MemoryRoomSync`: Room prima del book (insieme previsto prima della cancellazione), `forget` di un ID già assente ma `legacy-<id>`/mappato marca comunque Room, `forgetAndExclude`/`exclude` confrontano il book prima e dopo e marcano **tutti** i rimossi, i gemelli deduplicati in import (stesso testo normalizzato, `textKey`) si marcano insieme, `correct` aggiorna `memories.text` di un `legacy-<id>`. | le stesse (verdi) |
| **C7** | `MemoryEngineFixTest.c7NoUnsafePreviousSameBranch`, `c7NoPreviousAfterRoomReplay` | `CachedConversation.lastTurnSafe`: la risposta di prima va all'estrattore solo se il turno di prima, sullo stesso ramo e in questo processo, era sicuro (non privato, nessuna lettura esterna di `MemoryProvenance`, nessun allegato, niente «Condividi» non confermato, non bloccato, non da altra app, non temporaneo, non solo-dati-forniti) e non sembra un segreto. Replay da Room → `null`. | le stesse (verdi) |
| **C8** | `MemoryEngineFixTest.c8DeleteDropsAfterTurn`, `c8EditDropsAfterTurn`, `c8BranchSwitchDropsAfterTurn` | `AssistantEngine.afterTurnRuns`: ogni dopo-turno è un `Job` tracciato per conversazione e messaggio; `forget` (cancellazione) e `invalidateAfterTurn` (modifica, rigenerazione, cambio versione da `ChatViewModel.selectVersion`) lo fermano. Il cancello dell'estrattore (`MemoryExtractorGate`) ricontrolla prima dell'invio e a risposta arrivata che il messaggio sia ancora sul ramo attivo (`ConversationsRepository.isOnActivePath`, in transazione). Avvisi: `recordOutbox` → `appendMemoryNotices` → `clearOutbox`, e un registro rimasto a metà si riconsegna al primo turno (`replayOutboxOnce`). | le stesse (verdi) |
| **C9** | `MemoryEngineFixTest.c9CloseDuringStreamKeepsClosed`, `c9PrivateTurnKeepsSnapshot`; `MemoryFixUiTest.c9SessionCloseClosesSnapshot` | `sessionMemories` separato dalla cache di replay e legato a una generazione per conversazione (`closeConversation` la incrementa): un turno partito prima della chiusura non riscrive lo snapshot. Un turno privato invalida solo la cache di replay. `SessionController.onSessionClosed` (collegato in `PampaiSession` a `AssistantEngine.closeConversation` via `SessionEntryPoint.engine()`, pigro) chiude lo snapshot quando l'overlay lascia una conversazione. | le stesse (verdi) + `SessionCloseTest.leavingConversationClosesSnapshot` |
| **C10** | `MemoryFixUiTest.c10CardsFollowDurableState` | `ChatViewModel.MemoryCards`: le card di `memoryNoticesJson` si confrontano con `observeNotices()`, `observePending()` e `observeMemories()`; a cassaforte leggibile una domanda non più in attesa si chiude (`stale`) e un «Ho ricordato» il cui ricordo non c'è più perde «Annulla» (`undone`). | la stessa (verde) |
| **C11** | `MemoryEngineFixTest.c11ContactReadBlocksAfterTurn`, `c11RemindersReadBlocksAfterTurn`, `c11RicordaAfterContactAsks`, `c11ExternalAppRicordaRefused`, `c11ExternalAppDimenticaRefused`, `c11LaterTurnAfterShareExtracts`, `c11LockAtDispatchSkipsExtract`; `MemoryFixUiTest.c11SharedDraftKeepsShareOnRelease`, `c11VoiceCarriesShareSource` | `MemoryProvenance.EXTERNAL_READERS` è la lista unica per `ricorda` e per il motore; `ricorda`/`dimentica` rifiutano con `ctx.fromExternalApp`; la provenienza «Condividi» segue la bozza (`ChatViewModel.draftSource`: torna con la coda rilasciata, parte con la voce via `AssistantRuntime.startListening(..., source)`, si spegne a testo condiviso partito); blocco schermo ricontrollato al lancio e all'invio (`KeyguardManager.isDeviceLocked`). `MemoryAfterTurnAndD4Test` senza `delay(150L)`: aspetta i job (`AssistantEngine.awaitAfterTurn`, solo per le prove). | le stesse (verdi) + `MemoryFixUiTest.c11VoiceFromSharedDraftIsShare`, `c11AfterSharedSendNextIsApp`; `MemoryAfterTurnAndD4Test.contactAndReminderReadsBlockAfterTurn`, `plainTurnRunsAfterTurn`, `lockAtDispatchStopsExtractor` |
| **C12** | `ResearchMemoryFixTest.c12IncludeRemovesRoomExclusion`, `c12KeepExclusionExists`, `c12BlockedAppStopsResearch`; `MemoryFixUiTest.c12ForgetAppAlsoBlocks` | `MemoryRepository.includeExclusion` toglie anche da `aria_exclusions`, `ResearchProfile.reenable` anche dal book; `ResearchProfile.keepExclusion` trasforma un'esclusione `unmapped` in esclusioni concrete per fonte (`mantenuta:<chiave>\|<grant>`, una per grant noto) o, senza fonti, spegne «Ricorda da solo», poi `reenable` della vecchia e `migrateIfReady()`; `ProfileRoute` offre «Mantieni l'esclusione» e «Consenti di apprendere di nuovo». «Dimentica l'app» (`MemoryViewModel.forgetFromApp`) fa `forgetFromApp` **e** `setAppBlocked(true)`; un'app bloccata ferma anche la pubblicazione della ricerca. | le stesse (verdi) + `ResearchMemoryFixTest.c12KeepWithoutSourcesStopsAutoSave`, `c12KeepWithSourceExcludesGrant`; `ProfileViewModelTest.keepExclusionKeepsProtection` |
| **C13** | `MemoryEngineFixTest.c13NoMockkFallbackInEngine` | Via `readMemoryPrompt`/`readBookSnapshot` e i due rami `io.mockk.MockKException`; il prompt della memoria passa da `memory.prompt(...)` e gli errori arrivano al turno. Fixture aggiornate: `OrdinaryTurnPrivacyTest` (2), `ResearchAcceptanceTest` con `stubMemoryPrompt` (`MemoryPromptStubs.kt`: `prompt`, `listAiMemories`, `manuallyForgottenIds`, `pendingOutbox`); `MemoryClassificationIntegrationTest` usa già un `MemoryRepository` vero. | la stessa (verde) + le tre classi di fixture verdi |
| **C14** | `MemoryFixUiTest.c14LabelsPrecomputedOffMain` | `MemoryViewModel.appLabels: StateFlow<Map<String, String>>` calcolata su `Dispatchers.IO` per tutti i pacchetti di ricordi, domande, esclusioni e app bloccate (cache per pacchetto); `MemoryRoute` passa a `FluidMemoryPage` una lookup in memoria. Banner sola lettura e banner `blockedReason` sotto la pagina con `navigationBarsPadding` (prima il banner in cima aggiungeva una seconda fascia di barra di stato, perché `FluidScreen` legge già l'inset vero). | la stessa (verde) + `MemoryFixUiTest.c14LabelsResolvedOffMain` (asserzione sul filo corretta in `310fecb`) |

## Prove rosse sulla base (commit `802c424`, codice di `73bb675`)

| Classe | Rosse | Controlli verdi |
|---|---|---|
| `MemoryVaultFixTest` (`:core-assistant`) | 12 | — |
| `ResearchMemoryFixTest` (`:core-assistant`) | 10 | `c2AcceptedStaysRetrievable` |
| `MemoryEngineFixTest` (`:core-assistant`) | 18 | `c4SecretNeverInExtractor` |
| `MemoryFixUiTest` (`:feature-assistant`) | 6 | — |
| **Totale** | **46** | **2** |

Giri `gradle-slots`: `pampai-f12-3-rosse-1` non è partito (SDK non trovato: mancava `ANDROID_HOME` nell'ambiente del comando, nessuna
prova eseguita); `-2` è il giro completo delle quattro classi (`:feature-assistant` 6/6 rosse, `:core-assistant` 42 prove con 39 rosse);
`-3`…`-8` sono giri mirati su `MemoryEngineFixTest.c9*` e `c4*`, riscritte finché ognuna riproduceva il difetto (`-3`: 3/3 rosse;
`-6` è passato su `c9PrivateTurnKeepsSnapshot`, quindi quella versione non mostrava il difetto ed è stata riscritta; `-8`: `c9*` 2/2 rosse). Ogni rossa fallisce per il difetto che descrive (asserzione sul comportamento),
non per compilazione.

## Giro finale obbligatorio

Comando (via `gradle-slots`, dal worktree):
`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest --continue --max-workers=2`
(+ `--no-daemon --no-watch-fs`).

- **`f12-3-finale-1`** su `e10fd8a` — **FAIL**, exit 1 in 761 s: `:core-assistant` 585/0, `:app` 70/0, `assembleDebug`, `assembleProva`,
  `processReleaseManifest` riusciti; `:feature-assistant` **135 prove, 1 rossa**: `MemoryFixUiTest.c14LabelsResolvedOffMain`, con
  `AssertionError: Il PackageManager si legge solo fuori dal filo principale: [etichette-prova @coroutine#832, etichette-prova @coroutine#832]`.
  Il lavoro girava già fuori dal filo principale: la prova confrontava il nome esatto del filo, che col debug delle coroutine ha il suffisso
  `@coroutine#N`. Corretta la sola prova in `310fecb`.
- **`f12-3-finale-2`** su `310fecb` — **PASS**, exit 0 in 162 s (`BUILD SUCCESSFUL`). Le tre `testDebugUnitTest` sono state rieseguite
  (`--rerun`, XML scritti fra 04:01:39Z e 04:03:43Z); `assembleDebug`, `assembleProva` e `processReleaseManifest` risultano `UP-TO-DATE` sugli
  output del giro 1, perché `310fecb` tocca solo una prova di `:feature-assistant`.

### Totali XML (`D:\pampai-build\f12-3\<modulo>\test-results\testDebugUnitTest\`, giro `f12-3-finale-2`)

| Modulo | File XML | Prove | Fallite | Errori | Saltate |
|---|---|---|---|---|---|
| `:core-assistant` | 86 | 585 | 0 | 0 | 0 |
| `:feature-assistant` | 27 | 135 | 0 | 0 | 0 |
| `:app` | 9 | 70 | 0 | 0 | 0 |
| **Totale** | **122** | **790** | **0** | **0** | **0** |

Nessun elemento `<failure>`, `<error>` o `<skipped>` in nessun file. Le classi del giro: `MemoryVaultFixTest` 12/12, `ResearchMemoryFixTest`
13/13, `MemoryEngineFixTest` 20/20, `MemoryFixUiTest` 9/9, `MemoryAfterTurnAndD4Test` 9/9, `MemoryDefensesTest` 5/5,
`ProfileViewModelTest` 16/16, `SessionCloseTest` 1/1.

### APK (`apksigner verify --verbose --print-certs`, build-tools 37.0.0)

| APK | Variante / applicationId | Versione | SHA-256 del file | Firma |
|---|---|---|---|---|
| `app\outputs\apk\debug\app-debug.apk` (125 153 190 byte) | `debug` / `dev.pampa.pampai.debug` | 11 · `1.4.0` | `58abd912d42209a0dd1af033bb5b8c2e6757001105cfb66369f1169af321b21e` | **Verifies**, schema v3, 1 firmatario |
| `app\outputs\apk\prova\app-prova.apk` (17 623 588 byte) | `prova` / `dev.pampa.pampai.debug` | 11 · `1.4.0-prova` | `5dae26aa89c3f19c789f75ce570b9ac99f32f78b0f4855458e41ff4de586624f` | **Verifies**, schema v3, 1 firmatario |

Certificato (uguale per i due): `CN=Pampa, O=PampaStore, C=IT`, RSA 2048,
SHA-256 `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`,
SHA-1 `55c6ed740ca27d6d7ba49715112406803dafcbeb`; chiave pubblica SHA-256 `3d72663df1d34a4345f2636b165f0df8eecb7b369470c914416b89709f889d04`.
`local.properties` non è stato letto né stampato.

Controlli a parte: `git diff 73bb675..HEAD -- engine` vuoto (engine non toccato), nessuna modifica agli schemi Room esportati,
`PAMPAI_DB_VERSION = 8` (`core-assistant/.../db/PampaiDatabase.kt:438`).

## Fallimenti incontrati durante il giro (tutti risolti; il giro valido è `f12-3-finale-2`)

- `pampai-f12-3-rosse-1`: build non partita, SDK non trovato (comando lanciato senza `ANDROID_HOME`); rilanciata come `-2` con la variabile.
- `f12-3-finale-1` (giro finale obbligatorio su `e10fd8a`): 1 rossa in `:feature-assistant`, `MemoryFixUiTest.c14LabelsResolvedOffMain`, per il
  nome del filo con il suffisso del debug delle coroutine (dettagli sopra); corretta la prova in `310fecb` e rifatto **tutto** il comando
  obbligatorio (`f12-3-finale-2`, verde).

- `f12-3-c1c5c6` (b1): errore di compilazione `MemoryVault.kt:91` (`runCatching` dentro la lambda della delega del costruttore: «Cannot access '<this>' before the instance has been initialized»), sostituito con `try/catch`.
- `f12-3-c1c2c5c6` (b2, 34 prove mirate): 1 rossa, `ResearchMemoryIntegrationTest.researchRespectsBookExclusions`. Non era un difetto: con C12 l'esclusione fatta dalla memoria vale anche per la ricerca e la lettura viene rifiutata (`EXCLUDED`) prima di partire; la prova ora verifica il rifiuto **e** che niente entri nel book.
- `f12-3-full-b3` (core completo + feature completo): `:core-assistant` **585 prove, 1 rossa**, la nuova `ResearchMemoryFixTest.c12KeepWithSourceExcludesGrant`: collegava la fonte **dopo** aver scritto l'esclusione da chiarire, che ferma ogni lettura della ricerca (comportamento voluto); la prova ora collega prima. `:feature-assistant` **si è bloccata** sulla nuova `MemoryFixUiTest.c14LabelsResolvedOffMain`: l'esecutore di prova faceva `Thread.join` dentro `dispatch`, mentre il filo principale teneva il lock di `SharedFlow` che serviva al filo delle etichette (stallo visto con `jstack` sul worker della mia build). Build fermata con `gradle_cancel` (solo la mia), prova riscritta con un esecutore a filo singolo e un'attesa a condizione (massimo 5 s).

## Scelte e limiti (da sapere)

- **Sonda della cassaforte persa (C5):** con i segni presenti, `importLegacy` di una riga sentinella vuota (`id = -1`) dice se il book ha già il passaggio (`alreadyImported`). Fra il `commit` della sonda e la rimozione dei segni resta una finestra minima: un crash lì rifà il giro alla partenza successiva (idempotente).
- **Passaggio B** si verifica col conto (il passaggio A per ID). Un fatto `PENDING` (in attesa nel book) non si reimporta se la cassaforte va persa: il passaggio B porta solo gli `ACTIVE`.
- **Room prima del book** (C6): se il processo muore dopo Room e prima del book, il ricordo risulta dimenticato in Room e ancora nel book fino alla riprova, mai il contrario.
- **«Dimentica tutto» a cassaforte illeggibile** torna `0` e resta nel registro: Room non si tocca finché la cassaforte non si riapre (la sola lettura da Room nel frattempo mostra già vuoto).
- **Registro (`MemoryJournal`) illeggibile** = vuoto (nessun crash all'avvio).
- **`keepExclusion` senza fonti** spegne «Ricorda da solo» (protezione ampia sull'apprendimento automatico), come previsto dal piano.
- **Pubblicazione della ricerca fallita** (eccezione non di cancellazione): i fatti restano `PENDING` e invisibili (mai `ACTIVE` senza il book). Con la cassaforte non pronta al momento della sintesi i fatti nascono `ACTIVE` come prima (percorso legacy, nessuna cassaforte da sincronizzare).
- **Dopo-turno:** fra il controllo `afterReply` del cancello e il `remember` dentro `AiMemoryBook.afterTurn` resta una finestra minima (l'engine fa estrazione e scrittura in un passo solo, vedi difetti engine).
- Il preparatore del passaggio si registra in `migrateIfReady`: una `retryOpen` prima del primo avvio dei dati non lo fa girare (lo fa l'avvio).
- **Banner permanente** sulla pagina Memoria quando `memories` è vuota dopo `RESET`/`FRESH_START` con archivio messo da parte (come da piano: il passaggio aspetta).
- **Recinto dei ricordi con fonte (C3):** se una revoca arriva fra prompt e invio il turno si chiude come `privacy_invalidated` (non si ricostruisce il prompt).
- Gli errori di `memory.prompt` arrivano al turno (C13): non c'è più il ripiego silenzioso.
- **Lista dei lettori esterni (C11):** il piano cita `contatti_cerca` e `calendario_*`, che nel codice si chiamano `contatto_cerca` ed `eventi_calendario`; la lista unica copre anche `posizione`, `app_*`, `musica_*` di lettura, `playlist_brani`, `media_sistema`, `sveglia_prossima`, `conversazioni_cerca`, e ogni strumento con `app != null`.
- Banner della pagina Memoria **in fondo** (sopra la barra di navigazione) e non in cima: `FluidScreen` legge l'inset vero della barra di stato (`WindowInsets.statusBars.asPaddingValues()`, non consumabile da fuori), quindi un banner sopra la pagina dava sempre una fascia doppia.

## Deviazioni dalle regole

- **Modifiche con la shell invece di Write/Edit:** nel giro di correzioni alcune modifiche sono state fatte con script lanciati dalla Bash (un `sed -i` su `ResearchRunner.kt` che non ha cambiato niente, alcune sostituzioni con heredoc nel turno precedente, e uno script Python per `MemoryViewModel.kt`). Il risultato è stato riletto e compilato; nessun file fuori dal worktree è stato toccato.
- Un'attesa a sondaggio limitata (5 s, a condizione) resta in `MemoryFixUiTest.c14LabelsResolvedOffMain`, perché il lavoro gira apposta su un altro filo; tutte le altre attese del dopo-turno sono `join` sui job.
- I commit intermedi `46487ec`…`e10fd8a` sono ordinati per area; la compilazione e le prove sono state verificate sull'insieme (`e10fd8a` in `f12-3-finale-1`, `310fecb` in `f12-3-finale-2`), non commit per commit: `46487ec`, `b7223cf` e `c370b52` da soli non sono stati compilati.

## Difetti dell'engine (non toccato; da portare nell'engine)

1. `engine/engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/AiMemoryBook.kt:601` `setAppBlocked` chiude solo le domande con `source.fromApp` (`KindApp`), non quelle `KindResearch` della stessa app: lato app lo copre `MemoryRoomSync.setAppBlocked`.
2. `engine/engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/AiMemoryBook.kt:189` gli avvisi (`notices`) vivono solo in memoria: dopo un riavvio la chat non sa più niente delle domande e dei ricordi (lo coprono il registro `MemoryJournal`/outbox e `ChatViewModel.MemoryCards`).
3. `engine/engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/AiMemoryBook.kt:434` `afterTurn` fa estrazione e `remember` in un passo, senza un punto per ricontrollare (ramo attivo, chat cancellata) fra la risposta del modello e la scrittura; il tetto giornaliero usa lo stato privato del book.
4. `engine/engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/AiMemoryPolicy.kt:162` `AiMemorySignals.normalize` è `internal`: `MemoryRoomSync.textKey` ne duplica la regola per riconoscere i gemelli deduplicati da `importLegacy`.

## Cosa non è stato verificato

- Nessuna prova su dispositivo o emulatore (non richiesta in questo giro): la resa grafica dei banner della pagina Memoria e del dialogo «Chiarisci questa esclusione» è verificata solo dal codice e dalle prove Robolectric esistenti.
- Il blocco schermo reale (`KeyguardManager.isDeviceLocked`) è verificato solo con l'ombra di Robolectric.
- La perdita reale della cassaforte cifrata su disco e un crash vero del processo fra Room e book sono simulati (store in memoria, eccezioni iniettate), non provocati.
