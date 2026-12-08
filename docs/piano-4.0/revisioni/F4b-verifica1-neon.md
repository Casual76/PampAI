# Verifica indipendente giro 1 (`L1–L12`) — `F12.pampai.4b` («File e chat · Archive»)

- **Revisore:** Critico indipendente 2 (Gemini 4 Neon, `thought_level = xhigh`)
- **Ramo / Worktree:** `f12/4b-file-chat` (`D:\t3-worktrees\pampai\f12-4b`), HEAD `420da33`
- **Delta esaminato:** `d64553d..b053b2d` (prove rosse `4056751`, fix core `e39e936`, fix UI/gate `b053b2d`; report `420da33`), 34 file modificati (+1924 / -246)
- **Modalità:** sola lettura di tutti i 34 file del delta, degli schemi Room, dei commit e dei contratti di Fluid Engine R34 (`31ca700`); nessun altro file `F4b-verifica1-*.md` letto; nessun build Gradle eseguito; nessuna modifica ai sorgenti né a git.

---

## Verdetto: **NON SI UNISCE**

Le correzioni del giro 1 sono complessivamente **molto solide**: tutti i **Bloccanti** (Neon B1, Sol #1, #2, #3) e tutti i **Gravi** del giro precedente (G1, G2, G3, G5, Sol #4–#8 e il caso principale di G4) risultano chiusi con rigore, buona architettura e prove reali (10/12 punti `L1–L12` completamente verdi).

Tuttavia l'ispezione del codice reale contro i sorgenti di Fluid Engine R34 ha rilevato **2 rilievi Medi** (di cui **1 regressione introdotta da `e39e936` in L5** con test riscritto su una scelta che `ProviderFactory` rifiuta sempre a runtime, e **1 lacuna di cablaggio in L11** su `FromAppsViewModel` in contrasto con § 11.3 del report) e **2 rilievi Bassi/Nit**. Entrambi i rilievi Medi richiedono un ritocco chirurgico di poche righe senza toccare schemi né `engine/`, dopodiché il ramo sarà pronto per il merge.

**Sintesi residui:** 0 Bloccanti · 0 Gravi · 2 Medi · 2 Bassi/Nit.

---

## Tabella esito `L1–L12`

| # | Area / Brief | Esito | Verifica nel codice reale (`d64553d..b053b2d`) |
|---|---|---|---|
| **L1** | `PampaiRoot` / `EntryRequestEffect` + `AssistGateHandoff` (Neon B1 + Sol #3) | **VERDE** | `homeEntry(pending)` (`PampaiRoot.kt:216, 459`) e guardia in testa a `EntryRequestEffect` (`:547`) impediscono alla Home di consumare `assistChatId`/`assistApp` mentre `EntryNavigationEffect` sospende su `resolveAssistChat`. `AssistGateHandoff` (`AssistGateHandoff.kt:14-48`) rilascia ticket `UUID` one-shot in-memory (clock monotono `elapsedRealtime`, 30 s, max 16); `MainActivity.entryOf` (`MainActivity.kt:240-266`) legge `assistChat`/`assistApp` **solo** dal ticket consumato, forza `home = true` su extra forgiati e ripulisce tutti e tre gli extra dall'intent. |
| **L2** | Guardia revoca/generazione su `AssistChatStore` (Sol #1 + Neon G5) | **VERDE** | `beginOwnerRevoke`/`endOwnerRevoke` (cablati in `AssistRevocationCoordinator.kt:71-72, 92, 108`), `advanceOwnerGeneration`/`advanceAllGeneration` (in `AssistChatRepository.kt:45, 55`), `removed` + `chatGenerations` + `gates` sotto `synchronized(this)` → `synchronized(guardLock)` (nessuna inversione di lock). Su `put` rifiutato (`AssistChatStore.kt:142-154`), non scrive/ricrea la riga e chiama `discard(path)` fuori da transazione e lock (accodando in `assist_pending_deletes` se fallisce). Provata con barriera in `keep` su tutte e 3 le revoche. |
| **L3** | Difesa taglio PDF, PDF cifrati, `importPage`, cleanup `.part` (Sol #2, #11 + Neon N3) | **VERDE** | `AssistExecutor.fileChatPlan` (`:378-387`) verifica `parts.pdfPages(local) == pages.count` prima di leggere i byte di un PDF parziale (`!pages.whole`), rifiutando `FileUnreadable` con 0 chiamate al modello. `PdfBoxAssistPdfPages.open` (`:113-127`) chiude e rifiuta `doc.isEncrypted` (anche con password utente vuota) in `count` e `keep`. `keep` (`:60-111`) sostituisce `Splitter` con `copyPage` (`target.importPage`, mantiene risorse ereditate, rimuove beads/link/parent, zero info dict/XMP e zero log chiavi PDF) con `source` aperto fino a dopo `save` e `finally { if (!committed) runCatching { part.delete() } }` anche su `Error`. |
| **L4** | Monotonicità `last` + `AiAssistRedaction.scrub` (Sol #4 + Sol #5) | **VERDE** | `AssistChatStore.older` (`:289-306`) confronta prima `turnSeq(chatId, requestId)` poi `atMillis` sia in `put` (`keepLast`) sia in `recordLast` (`countQuestion` mantiene comunque il conteggio). `AssistExecutor.saveTurn` (`:457-461`) applica `AiAssistRedaction.scrub` sia a `question` sia ad `answer` per `OriginPampai`. |
| **L5** | Fallback OpenRouter `freeOnly` + decisione modello singola atomica (Sol #6 + Neon G4) | **PARZIALE (R1)** | **Decisione singola atomica:** ✅ `AssistFileChatService.ask` sceglie una volta, verifica `formFor`, propaga `AssistFileChoice(choice)` nel contesto; `AssistExecutor.fileChatPlan` riusa quella `choice` (o ne fa una sola dall'app), ricontrolla `formFor`, usa `choice.capabilities.text.chars` e costruisce `fileProvidersFor(..., choice)` su `(choice.provider, choice.model)`. **OpenRouter `freeOnly`:** ⚠️ **R1 (Medio, regressione)** — `PampaiAssistFileModels.kt:100` aggiunge incondizionatamente `OPENROUTER_FREE_ROUTER` anche quando `AiFreeOnly.limit(current, cat).chat == null`, scelta che `ProviderFactory.kt:104, 154` rifiuta sempre con `not_ready`, bloccando il failover su `GEMINI`/`GROQ`. Vedi anche **R3 (Basso)** su ordine `formFor` vs `choice == null`. |
| **L6** | `fileChatPlan` dentro `try` + `PersistenceFailed` (Sol #7 + Neon M5) | **VERDE** | `fileChatPlan` è dentro `try` (`AssistExecutor.kt:166`): ogni errore di preparazione salva il turno fallito in `assist_chat_turns`. `appendTurn` (`AssistChatStore.kt:230-239`) scrive turno + `recordLast` in una singola transazione Room; in caso di fallimento di scrittura con risposta arrivata (`!saved && failure == null`), `AssistExecutor` lancia `AssistFilePersistenceException` → `Outcome.PersistenceFailed` in `AssistFileChatService.kt:185-186` senza ritentare il provider e senza incrementare `questions`/`sent`. |
| **L7** | Singolo `popBackStack()`, `mutate`/repo su IO durevole K6, PA-22, `EntryPoint` (Neon G1, G2, N1 + Sol #8) | **VERDE** | Guardia locale `left` in `AssistFileChatRoute.kt:60-68` e nessun `onDone` ridondante in `AssistFileChatViewModel.delete`. `AssistChatStore.mutate` (`:121-124`) passa su `withContext(io)` prima di `synchronized(this)`. `AssistChatRepository` (`deleteChat`, `deleteAppChats`, `deleteAllChats`) e `FromAppsViewModel.clearAll` girano in `AssistDurable.run` (`SupervisorJob() + Dispatchers.IO` + `NonCancellable`). `observeChats`/`observeChat`/`observeTurns` attendono `awaitUsable()` (PA-22). `AssistFileCleanupEntryPoint.cleanup()` è `dagger.Lazy` verificato da `DataStartupWiringTest.kt:94-99`; commento `AssistGateActivity.kt:20-21` corretto. |
| **L8** | `correctFileTokens` su `Original`/`Text` + rinnovo 30 gg dopo invio reale (Neon G3 + Sol #10) | **VERDE** | `historyChars` calcolato prima di `orchestrator.ask` (`AssistExecutor.kt:359`); `nonFileChars = (intro?.length ?: 0) + turn.user.length` esclude `<file-…>` su `Text` (`:417`); correzione saltata se `toolsOffered || result.toolsUsed.isNotEmpty()` (`:430`); cache invalidata da `FileTokensKey(provider, model, form, path, chars)`. Rinnovo 30 giorni tolto da `AssistFileChatService.ask` e spostato in `AssistExecutor.renewAfterAnswer` (`:184, 441-445`) solo se `SpendFence` ha osservato una risposta reale del modello (`plan.answered`, `:213, 617, 629`). |
| **L9** | `PampaiAssistFileStorage`, ordine cleanup, `Result.retry()`, guarigione `FileExpired` (Sol #9 + Neon N2, M2, N4) | **VERDE** | `PampaiAssistFileStorage.inside` (`:148-154`) ritorna `canonicalFile` e rifiuta directory; `keep` pulisce `target` parziale su qualsiasi `Throwable` (`:76-80`); `CopyNotQueuedException` loggato in `AssistChatRepository.kt:79` con solo tipo causa (SEC-35). `AssistFileCleanup.run` (`:57-67`) esegue `retryPendingDeletes()` prima di `sweepFiles()`, evita doppio `sweepFiles(true)` via `hostBuilt` (`PampaiAssistHosting.kt:84`), conta `pendingLeft` alla fine; `AssistFileCleanupWorker.doWork` ritorna `Result.retry()` se `pendingLeft != 0`. `markFileExpired` (`AssistChatStore.kt:255-264`) guarisce subito sia da `AssistFileChatService.ask` sia da `AssistExecutor.fileChatPlan`. |
| **L10** | `ToolsCallerOnly` su chat file fidata con strumenti accesi (Neon M6) | **VERDE** | `AssistFileChatService.kt:147` usa `AiAssistRequest.ToolsCallerOnly` (solo letture dell'app proprietaria, zero `WebTools` per `AssistToolTable.kt:65`); `AssistFileFixesTest.trustedToolsNeverReachTheWeb` lo verifica contro il catalogo reale (`RegistryHolder(PampaiVariant.Release)`) che monta `cerca_web` e `leggi_pagina`. |
| **L11** | UI `fileExpired` per ora, bozza, `modelName`, `ON_RESUME`, `keepDays`, pillola/`Info`, `FromAppsRoute`/`AssistAppsRoute` (Neon M1–M4, N5 + Sol #12–#13) | **PARZIALE (R2)** | Su `AssistFileChatRoute`/`AssistFileChatViewModel` tutto ok (`now = clock()`, bozza preservata fino a incremento `sent`, `modelName` esposto a `FluidAssistFileModelSwitch`, `ON_RESUME` → `refresh()`, `keepDays` dall'host, `partialPages()` + `notice` con `FluidTone.Info` «Pagine scelte dall'app»). Su `FromAppsRoute` e `AssistAppsRoute` conteggi, chip, sottotitolo e dialoghi corretti (niente `"0 voci"`). **MA R2 (Medio):** `FromAppsViewModel.kt:75` passa `.map(::fileChatSummaries)` con `now = null`, quindi in «Dalle app» la scadenza per orologio non scatta prima del worker (in contrasto con § 11.3 del report). |
| **L12** | Qualità delle 37 nuove prove, TDD, nomi `< 50` caratteri, integrità schemi/`engine/` | **VERDE (con nota su R1)** | 37 nuove `@Test` + 1 sostituzione della tautologica (`pagesKeptForPdfChatAreShown` → `keptCopyHoldsOnlyChosenPages`), tutte concrete (trigger SQLite, `TinyHttpServer`, `ResearchWorkerFactory`, `ShadowLog`, barriere `CountDownLatch`, `NavHost` reale), commit prove rosse `4056751` separato dai fix, tutti i nomi `< 50` caratteri (max 42). Unica nota: `PampaiAssistFileModelsTest.freeOnlySkipsPaidOpenRouter` va riallineato insieme a R1. |

---

## Rilievi residui

### Medio

#### R1. Regressione in L5: `PampaiAssistFileModels` sceglie `OPENROUTER / openrouter/free` anche quando `AiFreeOnly.limit.chat == null` (garantendo `not_ready` in `ProviderFactory` e oscurando `GEMINI`/`GROQ`)
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/PampaiAssistFileModels.kt:76-86, 91-106, 115-123`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/files/PampaiAssistFileModelsTest.kt:65-107`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:756-765`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/ProviderFactory.kt:85-105, 152-156`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/keys/AiModelStyle.kt:267-268, 304-316`
- **Scenario concreto (dimostrato contro il codice reale dell'engine):**
  1. L'utente ha `freeOnly = true`, `chatOrder = [OPENROUTER, GEMINI]` (entrambi con chiave verificata) e un catalogo OpenRouter salvato senza modelli gratuiti né `openrouter/free` — esattamente il fixture di `PampaiAssistFileModelsTest.freeOnlySkipsPaidOpenRouter` (`ModelCatalogue(listOf(paid), emptyList())`)!
  2. `AiFreeOnly.limit(current, cat)` (`AiModelStyle.kt:308-310`) restituisce `Models(chat = null, deep = null, ...)` perché `cat != null` e né `plan.chat` né `openrouter/free` compaiono in `cat.chat` (come documentato esplicitamente a `AiModelStyle.kt:267-268`).
  3. Ciò nonostante, `PampaiAssistFileModels.candidates` (`:100`) aggiunge incondizionatamente `out += AiDefaults.OPENROUTER_FREE_ROUTER` (e se `deepModel`/`selectedModel` fosse un `:free` con `chatModel` a pagamento e catalogo privo di gratuiti, verrebbe comunque accettato da `choice()`).
  4. `choose()` restituisce `Choice(OPENROUTER, "openrouter/free", routed = true)` (solo testo) invece di scorrere a `GEMINI` (che invece funziona e legge PDF e foto in originale).
  5. Quando la domanda parte, `AssistExecutor.fileProvidersFor` (`:763`) chiama `ProviderFactory.build(OPENROUTER, plain)`, che crea `FreeOnlyChatProvider(client, catalogue, hasFreeChat = (free.chat != null), clock)` (`ProviderFactory.kt:104`). Con `free.chat == null`, `hasFreeChat` è **`false`**: `FreeOnlyChatProvider.checkModel` (`ProviderFactory.kt:154`) **rifiuta incondizionatamente ogni richiesta** (incluso `openrouter/free`!) con `AiError.RateLimited(freeModelCap = true, httpCode = null)` → `AssistExecutor.ask` lo trasforma in **`not_ready`** e, poiché `fileProvidersFor` fissa un solo fornitore, non fa mai failover su `GEMINI`.
  6. **Nota algebrica:** quando `free.chat != null`, `free.chat` (già inserito alla riga `:99`) soddisfa sempre `AiFreeOnly.isFree(free.chat, cat)` (e vale già `OPENROUTER_FREE_ROUTER` quando `cat == null` o quando `openrouter/free` è nel catalogo). Pertanto la riga `:100` si attiva **esclusivamente** nel caso `free.chat == null`, cioè nell'unico caso in cui `ProviderFactory` garantisce il fallimento `not_ready`.
  7. Rispetto a `d64553d` è una **regressione reale**: prima del delta il caso `[OPENROUTER, GEMINI]` con catalogo senza gratuiti ricadeva correttamente su `GEMINI`; in `4056751` il test `freeOnlySkipsPaidOpenRouter` è stato modificato per asserire `OPENROUTER / openrouter/free` senza passare da `ProviderFactory`, mascherando il guasto a runtime.
- **Direzione di fix:**
  - In `PampaiAssistFileModels.kt`: rimuovere la riga `:100` (`out += AiDefaults.OPENROUTER_FREE_ROUTER`) e, quando `AiFreeOnly.applies(current, provider)` è vero, verificare `AiFreeOnly.limit(current, cat).chat != null` dentro `choice(...)` (o prima di generare candidati per OpenRouter), così da allineare esattamente `choose` alla condizione `hasFreeChat` di `ProviderFactory.create`.
  - Nei test (`PampaiAssistFileModelsTest`):
    - con `cat = ModelCatalogue(listOf(paid), emptyList())` e `[OPENROUTER, GEMINI]`, `choose` deve saltare OpenRouter e scegliere `GEMINI` (e con solo `OPENROUTER`, ritornare `null`);
    - per il caso OpenRouter + `freeOnly = true` con `deepModel` a pagamento, usare un catalogo realistico che contenga un modello gratuito o `openrouter/free` (oltre al caso `catalogue = null`, già coperto) — e opzionalmente verificare anche con `ProviderFactory` che la scelta prodotta non venga rifiutata da `FreeOnlyChatProvider`.

#### R2. Lacuna in L11: `FromAppsViewModel` non passa l'orologio a `fileChatSummaries` (copia scaduta per l'ora resta «Copia attiva» in «Dalle app»)
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsViewModel.kt:49-76` (riga `:75`)
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatModels.kt:68-95`
  - `docs/piano-4.0/F4b-report.md:229`
- **Scenario concreto:**
  1. Una chat dei file supera `fileUntilMillis` (`now >= fileUntilMillis`) prima che giri il worker giornaliero `AssistFileCleanupWorker`.
  2. `FromAppsViewModel.kt:75` esegue `chats.survivingDatabaseErrors(...).map(::fileChatSummaries)`: il riferimento a funzione lega il parametro opzionale `now: Long? = null` a `null`.
  3. Con `now == null`, `AssistChatEntity.copyActive(null)` (`AssistFileChatModels.kt:70`) ignora `fileUntilMillis` e restituisce `true`.
  4. L'utente vede **«Copia attiva»** nella lista «Dalle app», ma toccando la card entra in `AssistFileChatRoute` (`AssistFileChatViewModel.kt:111`, che invece passa `now = clock()`) e vede **«La copia del file non c'è più»**.
  5. Inoltre `F4b-report.md:229` dichiara `fileActive/fileExpired anche per l'ora (UI e «Dalle app»)`, ma `AssistFileChatUiTest.expiredByClockShowsExpired` testa direttamente `fileChatSummaries(..., now = ...)` senza passare da `FromAppsViewModel`.
- **Direzione di fix:** aggiungere `private val clock: () -> Long = System::currentTimeMillis` al costruttore interno di `FromAppsViewModel` e cambiare la riga `:75` in `.map { fileChatSummaries(it, now = clock()) }`, con un piccolo test su `FromAppsViewModel` (o `groups`).

---

### Basso / Nit

#### R3. `AssistFileChatService.ask` (`:138-139`) e `check` (`:103`): senza alcun provider verificato (`choose == null`) su file `Original` mostra `FileNeedsText` invece di `NotReady`
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileChatService.kt:100-104, 131-139`
- **Dettaglio:** in `ask()`, la riga `:138` chiama `AiAssistFileChecks.formFor(current, choice?.capabilities)` **prima** della riga `:139` (`choice ?: return@withChat Outcome.Failed(AiAssistError.NotReady)`). Poiché `AiAssistFileChecks.formFor(originalFile, null)` restituisce `FileNeedsText` (`AiAssistChats.kt:286`), se l'utente non ha alcuna chiave verificata ottiene `Outcome.Blocked(FileNeedsText)` (banner «Il modello scelto adesso in PampAI non legge questo file così com'è», senza nome modello) invece di `Outcome.Failed(NotReady)` («Aria non è pronta: controlla le chiavi e il modello per i documenti»). Invertire le due righe (e in `check()` ritornare `null` se `choose(chatId) == null`) rende il messaggio coerente.

#### R4. Nit minori UI / efficienza
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsRoute.kt:298`: il titolo del dialogo «Togli app» recita ancora `"Togliere le voci di ${group.label}?"` anche quando `group.entries.isEmpty()` e ci sono solo chat dei file (il corpo invece è già corretto con `fromAppsWhat`).
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistFileChatViewModel.kt:137-139`: `refresh()` invoca `models.choose(chatId)` tre volte in sequenza su IO (`check`, `costOf`, `modelNameOf`), dove una sola chiamata `choose(chatId)` basterebbe per ricavare sia `capabilities` sia `modelName`.

---

## Sezione integrità

Tutti i controlli di integrità sul ramo `f12/4b-file-chat` (HEAD `420da33`, codice `b053b2d`) sono **VERDI**:

- **Stato git e commit:** working tree pulito; cronologia TDD ordinata (`4056751` prove rosse con soli stub inerti → `e39e936` fix core → `b053b2d` fix UI/gate → `420da33` report § 11).
- **Submodule `engine/` e `engine.properties`:** `git diff origin/main..HEAD -- engine engine.properties` è **vuoto**; `engine/` è fermo a `31ca700a22961fd754039b8b94b7e4f98695a6f6` (R34) con working tree pulito.
- **Schemi Room (`7..11.json`):** `core-assistant/schemas/.../{7,8,9,10}.json` hanno `git diff origin/main..HEAD` **vuoto** (byte-identici); `core-assistant/schemas/.../11.json` ha `git diff d64553d..HEAD` **vuoto** (invariato rispetto al giro precedente; aggiunte solo query DAO `countQuestion`, `expireFile`, `turnSeq`).
- **Prove (`L12`):** 37 nuovi metodi `@Test` aggiunti in `d64553d..b053b2d` + sostituzione di `pagesKeptForPdfChatAreShown` con `keptCopyHoldsOnlyChosenPages`; **tutti** i nomi sono `< 50` caratteri (massimo: `il worker delle copie non apre il database` = 42 caratteri; massimo camelCase: `directAssistExtrasWithoutTicketGoHome` = 37 caratteri).
- **SEC-35 e segreti:** unico nuovo `Log.w` nel delta di `src/main` è `AssistChatRepository.kt:91`, chiamato solo con stringhe fisse + `simpleName` della classe d'eccezione (nessun path, nome file, `chatId` o testo utente). Scansione per pattern di chiavi/segreti (`gsk_`, `AIza`, `sk-or-`, `sk-ant-`, `BEGIN PRIVATE`) nel delta `d64553d..b053b2d`: **0 occorrenze**. `local.properties` mai letto né toccato.
