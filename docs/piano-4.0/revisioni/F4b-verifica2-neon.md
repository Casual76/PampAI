# Verifica indipendente giro 2 — `F12.pampai.4b` («File e chat · Archive»)

- **Revisore:** Critico indipendente 2 (Gemini 4 Neon, `thought_level = xhigh`)
- **Ramo / Worktree:** `f12/4b-file-chat` (`D:\t3-worktrees\pampai\f12-4b`), HEAD `ba782dd`
- **Delta esaminato:** commit `ba782dd` (`4737d76..ba782dd`, 12 file modificati, +526 / -59) contro i sorgenti completi del ramo e Fluid Engine R34 (`31ca700a22961fd754039b8b94b7e4f98695a6f6`)
- **Modalità:** sola lettura statica di tutti i 12 file del delta, dei file chiamanti e dei contratti dell'engine (`ProviderFactory.kt`, `AiModelStyle.kt`, `AiAssistHost.kt`, `AiAssistChats.kt`, `AiAssistWriting.kt`, `AiOrchestrator.kt`, `Model.kt`); nessun altro file `F4b-verifica1-sol.md` né `F4b-verifica2-*.md` letto; nessuna modifica ai sorgenti né a Git; `local.properties` mai letto; **Gradle / esecuzione suite / dispositivo: `NV`** (in esecuzione in parallelo altrove).

---

## Verdetto: **SI UNISCE**

Tutti i **4 rilievi** della verifica giro 1 (**R1, R2 Medi** e **R3, R4 Bassi/Nit**) sono **chiusi in modo completo e pulito** su codice reale e test dedicati. Anche tutti gli altri ritocchi del commit `ba782dd` (guardia ammissione pre-primo-`put` via `ThreadLocal`, `older()` con priorità ai turni persistiti, logging SEC-35 in `discard()`, `MAX_TRACKED = 16_384`, rimozione immediata PDF intero su taglio incoerente, guarigione `!local.isFile` prima di `formFor`, `FileChatPlan.observeAnswer`/`carriesFile`/`sentNonFileChars` per rinnovo copia e `correctFileTokens` su storia compattata, rafforzamento `trustedToolsNeverReachTheWeb`) sono coerenti, privi di regressioni, deadlock, memory leak o violazioni SEC-35.

**Sintesi residui:** 0 Bloccanti · 0 Gravi · 0 Medi · 0 Bassi *(2 micro-note informative non bloccanti riportate in calce)*.
**Stato build/test runtime e dispositivo:** `NV` (subordinato al verde della suite Gradle e degli APK firmati in esecuzione parallela).

---

## Tabella esito R1–R4

| # | Rilievo giro 1 | Esito | Verifica nel codice reale (`4737d76..ba782dd` vs Fluid Engine R34 `31ca700`) |
|---|---|---|---|
| **R1** | Medio (L5) — OpenRouter `freeOnly` allineato a `ProviderFactory` | **VERDE (CHIUSO)** | `PampaiAssistFileModels.kt`: rimosso `out += AiDefaults.OPENROUTER_FREE_ROUTER` incondizionato; in `candidates()` (`:96-102`) se `AiFreeOnly.applies(current, provider)` usa `val freeChat = free.chat ?: return emptyList()` e aggiunge `free.deep` + `freeChat`; in `choice()` (`:119-120`) verifica `AiFreeOnly.applies(current, provider) && AiFreeOnly.limit(current, cat).chat == null -> return null` oltre a `FreeOnly.blocksAttempt(...)`. Allineamento algebrico 1:1 con `ProviderFactory.create` (`ProviderFactory.kt:85-105`, `hasFreeChat = free.chat != null`), `FreeOnlyChatProvider.checkModel` (`:152-156`) e `AiFreeOnly.limit` (`AiModelStyle.kt:304-316`): OpenRouter viene scelto se e solo se `hasFreeChat && isFree`, altrimenti si scorre su `GEMINI`/`GROQ` (o `null`). `PampaiAssistFileModelsTest.kt`: `freeOnlySkipsPaidOpenRouter` (`:65-86`) verifica `limit.chat == null`, `[OPENROUTER, GEMINI] -> GEMINI`, `[OPENROUTER] -> null`, `freeOnly = false -> OPENROUTER`; `freeOnlyPicksFreeOpenRouterFromCatalog` (`:90-113`) verifica catalogo misto con `free = true, supportsTools = true` (`limit.chat != null`) e default con `catalogue = null` (`openrouter/free`, `limit.chat != null`). |
| **R2** | Medio (L11) — Scadenza per orologio in `FromAppsViewModel` | **VERDE (CHIUSO)** | `FromAppsViewModel.kt`: aggiunto `clock: () -> Long = System::currentTimeMillis` al costruttore interno (`:58`, default `System::currentTimeMillis` da `@Inject` `:67`), `refreshTick = MutableStateFlow(0)` (`:70`), `fun refresh()` (`:105-107`), e `combine(..., refreshTick)` che chiama `fileChatSummaries(rawChats, now = clock())` (`:74-80`). `FromAppsRoute.kt:89`: cablato `LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }`. In parallelo `AssistFileChatViewModel.kt:105, 162` aggiunge `tick = it.tick + 1` in `Local` così anche la pagina dettaglio rivaluta `clock()` a Room e modello invariati. `AssistFileChatUiTest.kt`: `fromAppsViewModelMarksExpiredByClock` (`:433-471`) e `detailRefreshUpdatesExpiredByClock` (`:475-486`) provano entrambi i ViewModel reali con orologio `AtomicLong` + `vm.refresh()` sulle rispettive Route Compose. |
| **R3** | Basso — Ordine `choice == null` vs `formFor` in `AssistFileChatService` | **VERDE (CHIUSO)** | `AssistFileChatService.kt`: in `ask()` (`:142-143`) il controllo `choice ?: return@withChat Outcome.Failed(AiAssistError.NotReady)` precede `AiAssistFileChecks.formFor(current, choice.capabilities)` (e la guarigione `gone(current, now)` resta a `:129-133` prima della scelta modello); in `check(chatId, choice)` (`:103-108`) `val caps = choice?.capabilities ?: return null` evita il banner di formato quando nessun servizio è verificato. Tutti i siti di chiamata (`AssistFileChatViewModel.kt:79, 86`, `AssistFileContinuationAndExpiryTest.kt:180-200`) sono compatibili senza ambiguità di overload. Provato in `AssistFileFixesTest.noVerifiedModelReturnsNotReadyOnOriginal` (`:611-619`). |
| **R4** | Nit — Titolo dialogo `FromAppsRoute`, deduplica `models.choose`, `seenSent` | **VERDE (CHIUSO)** | `FromAppsRoute.kt:302-306`: titolo del dialogo «Togli app» differenziato per sole chat (`"Togliere le chat di …?"`), misto (`"Togliere la cronologia di …?"`) e sole voci (`"Togliere le voci di …?"`). `AssistFileChatViewModel.kt:84-90, 148-164`: nel costruttore `@Inject` di produzione `inspectModel` invoca `models.choose(id)` **una sola volta** per `refresh()` e ne ricava `service.check(id, choice)`, `cost` e `modelName` in modo atomico (mantenendo la compatibilità coi test sul costruttore interno). `AssistFileChatRoute.kt:112`: `seenSent` passato da `rememberSaveable` a `remember(state.chatId) { mutableStateOf(state.sent) }`, così alla ricreazione del processo riparte da `state.sent` (`0`) senza svuotare la bozza ripristinata, mentre nei cambi di configurazione `stateIn` mantiene `state.sent` e la bozza resta preservata. |

---

## Controllo regressioni sugli altri ritocchi del commit `ba782dd`

### 1. `PampaiAssistHosting.kt` + `AssistChatStore.kt` — **VERDE**

- **Guardia ammissione pre-primo-`put` (`ThreadLocal<PendingAdmission>`):**
  - `PampaiAssistHosting.build` (`:138-158`) avvolge `files.reader` (`providerOwner` → `chatStore.markAdmissionStart(owner)`) e `ready` (`trackedReady` → `chatStore.refreshAdmissionOnThread(state.ready)`).
  - Verificato contro `AiAssistHost.kt` (R34): nel percorso di nuova chat file (`askChat` → `chatRefusal`), `providerOwner` gira al passo 6 (`:762`), `ready()` al passo 10 (`:780`, subito prima di `synchronized(lock) { sessions[id] = it }` a `:637-653`), e `f.chats.put(ready = false)` subito dopo (`:658`) sullo **stesso filo** (Binder).
  - `AssistChatStore.put` (`:148-152`) legge e consuma (`pendingAdmission.remove()`) `admitted` sul filo chiamante **prima** di `write { ... }` (che cambia filo via `runBlocking(io)`). In `refuses` (`:439-443`), se `!record.ready && admitted != null && admitted < min`, marca `removed[record.chatId] = true` e rifiuta il `put`, cosicché anche `runChat` (`AiAssistHost.kt:841`, `expireStoredFile` → `null` → `ChatNotFound`) ed un eventuale `commit` successivo (`ready = true`) scartino chat e copia senza mai chiamare il modello.
  - **Ordine dei lock / deadlock:** `markAdmissionStart` e `refreshAdmissionOnThread` acquisiscono solo il lock foglia `guardLock`; tutte le operazioni di scrittura mantengono la gerarchia stretta `synchronized(this)` → `synchronized(guardLock)`; `discard(path)` gira fuori da transazione e monitor. **Nessun rischio di deadlock.**
  - **Memory leak / stale `ThreadLocal`:** `PendingAdmission(val owner: String, val generation: Long)` è un valore immutabile di 2 campi senza riferimenti a `Context`/`Activity`/buffer su un pool Binder limitato → **nessun leak**. Su percorsi che chiamano `providerOwner` senza arrivare a `put(ready = false)` (es. rimando file su chat esistente o rifiuto successivo in `chatRefusal`), il valore residuo sul filo Binder viene sempre sovrascritto da `providerOwner` + `ready()` alla successiva nuova chat file (`chatNew == true` richiede sempre `files.isNotEmpty()` a `AiAssistHost.kt:729`) e controlla comunque `it.owner == record.owner`; inoltre in `.4b` `texts = null` (`PampaiAssistHosting.kt:168`).
  - **Pulizia `chatGenerations` e `MAX_TRACKED`:** `advanceAllGeneration()` (`:408`) rimuove le voci con `value < minForAll` (`removeIf`, API 24+, pienamente supportato con `minSdk 29` verificato in `core-assistant/build.gradle:17`); sicuro perché ogni riga ancora presente in Room senza chiave vale `0L < minForAll` (`:428`) e ogni riga cancellata è tracciata in `removed` (`:429, 450`). `MAX_TRACKED` alzato da `2_048` a `16_384` (`:473`).
  - **Copertura prove:** `clearHistoryBeforeFirstPutDropsChat`, `deleteAllBeforeFirstPutDropsChat`, `otherAppClearKeepsPendingNewChat` (`AssistFileFixesTest.kt:182-269`) esercitano il varco reale con barriera `beforePut` prima del monitor.
- **`older()` con priorità a turni persistiti (`AssistChatStore.kt:324-328`):**
  - Se `incoming` non ha riga in `assist_chat_turns` (`a == null`) e `stored` ce l'ha (`b != null`), `older` ritorna `true` (conserva `last` persistita); viceversa `a != null && b == null` ritorna `false` (un turno persistito prevale su uno senza riga).
  - Verificato su tutti i percorsi: in `AssistExecutor.execute` (`:186`) `saveTurn` gira sempre in `finally(NonCancellable)` prima di restituire a `AiAssistHost.recordChat`, e in `AssistChatStore.appendTurn` (`:255-256`) `insertTurn` precede `recordLast` nella stessa transazione; quindi un turno normale ha sempre `a != null`. Provato da `failedInsertAppFinishKeepsNewerLast` (`AssistFileFixesTest.kt:321-338`).
- **Logging SEC-35 in `discard()` (`AssistChatStore.kt:175-186`):**
  - `CopyNotQueuedException` intercettata prima della superclasse `java.io.IOException`, poi `Exception`. I due `Log.w(TAG, ...)` emettono solo stringhe fisse e `simpleName` della classe d'eccezione (mai `e.message`, `path`, `chatId`, nome file o testo utente). Conforme a SEC-35.

### 2. `AssistExecutor.kt` — **VERDE**

- **`!local.isFile` prima di `formFor` (`:340-348`):**
  - Se la copia sul disco è già sparita, `fileChatPlan` esegue subito `parts.chats.markFileExpired(chat.chatId, clock())` e lancia `FileExpired` prima di `AiAssistFileChecks.formFor`, impedendo che un modello incompatibile lasci la chat bloccata su `FileNeedsText`. Provato da `missingCopyHealsBeforeIncompatibleModel` (`AssistFileFixesTest.kt:597-607`).
- **Rimozione immediata copia PDF intera su `counted != pages.count` (`:379-391`):**
  - In caso di discrepanza sul numero di pagine di un PDF tagliato (`!pages.whole`), chiama `runCatching { parts.chats.markFileExpired(chat.chatId, clock()) }` (che azzera `filePath` in Room e cancella subito la copia da disco o la accoda in `assist_pending_deletes`) prima di lanciare `FileUnreadable`. Sul percorso app `AiAssistHost.recordChat` (`:981`) rilegge la voce da Room, quindi non ripristina mai il percorso rimosso. Provato da `uncutPdfIsUnreadableBeforeModel` (`AssistFileFixesTest.kt:274-291`) sia sul percorso app sia su quello PampAI.
- **`FileChatPlan.observeAnswer` / `carriesFile` / `sentNonFileChars` + `SpendFence` (`:213, 437-441, 514-548, 644-676`):**
  - `SpendFence` invoca `onAnswer(request)` una volta sola in `complete` e una sola volta al primo delta in `stream` (tramite guardia `observed`, evitando ricalcoli per ogni chunk).
  - `carriesFile(request)`:
    - su `Original` (`attachments.isNotEmpty()`) verifica `request.messages.any { it is Message.User && it.hasBinaryParts }` (verificato in `Model.kt:51`: `parts.any { !it.isText }`);
    - su `Text` (`fileTextBlock != null`) verifica che il messaggio utente contenga `fileTextBlock` (`<file-…>` con sigillo esadecimale casuale fresco di turno, generato da `AiAssistPrompt.file` in `AiAssistWriting.kt:36-40`, assente nella trascrizione di `AiOrchestrator.summarize`).
    - Di conseguenza una chiamata di solo riepilogo storia (`AiOrchestrator.summarize`, `AiOrchestrator.kt:1423-1433`) non attiva mai `answered` né `sentNonFileChars`, quindi non rinnova mai la scadenza di 30 giorni se la chiamata col file fallisce (`summaryReplyAloneNeverRenewsCopy`, `AssistFileFixesTest.kt:539-558`).
  - `nonFileCharsOf(request)` copre in modo esaustivo tutte le 4 sottoclassi di `sealed interface Message` (`Model.kt:41-63`), somma i soli caratteri testuali effettivamente inviati (su `Original` `Message.User.text` esclude automaticamente le parti binarie; su `Text` sottrae `fileTextBlock.length`) e aggiorna `sentNonFileChars`. In `correctFileTokens` (`:438-441`), questo rende accurata la correzione anche dopo compattazione della storia o `trimForContext` (`compactedHistoryCorrectsFileTokens`, `AssistFileFixesTest.kt:562-593`).
- **`AssistFileFixesTest.trustedToolsNeverReachTheWeb` (`:668-690`):**
  - Rafforzato montando tool reali dell'app proprietaria (`archivio_leggi`, `archivio_salva`) accanto ai tool web locali (`cerca_web`, `leggi_pagina`), provando sia l'inclusione positiva della lettura (`archivio_leggi in names`) sia l'esclusione delle scritture e del web.

---

## Note informative non bloccanti (osservazioni minori)

1. **`AssistExecutor.kt:531-532` (`carriesFile` su chat `Text` con strumenti accesi e 400 `tool_use_failed` al giro 1):** il ramo `fileTextBlock != null` controlla `request.messages.lastOrNull { it is Message.User }` invece di `any`. Se in una chat file fidata in forma `Text` con strumenti manualmente accesi il fornitore rispondesse `400 tool_use_failed` al primo giro prima di qualunque delta, `AiOrchestrator.kt:1760-1761` accoderebbe un `Message.User(toolCallRejected)` rendendo falso `lastOrNull` sul retry (unico effetto: mancato rinnovo TTL su quel singolo turno ritentato; nessun impatto su risposta, sicurezza o integrità). Non è una regressione né un blocco; eventuale micro-raffinamento futuro (`any`).
2. **KDoc lievemente datati + nota per `.4c`:** `AssistChatStore.kt:71` riporta ancora «qui non si scrive nessun log» (ora esistono i due `Log.w` SEC-35 di `discard()`) e `PampaiAssistFileModels.kt:35-37` menziona ancora il vecchio comportamento del router dei gratuiti in KDoc. Inoltre, quando in `.4c` verranno montate le chat di testo (`texts != null`, oggi `null`), il percorso `v5Refusal` non chiama `providerOwner`, quindi converrà allineare anche l'ammissione delle chat di testo sul `ThreadLocal` se si estenderà questa guardia al protocollo 5.

---

## Sezione integrità

Tutti i controlli di integrità su `D:\t3-worktrees\pampai\f12-4b` (HEAD `ba782dd`, `minSdk 29`) sono **VERDI**:

- **Stato Git:** working tree pulito prima del salvataggio di questo rapporto; nessuna modifica a sorgenti o indice Git eseguita da questa verifica.
- **`engine/` e `engine.properties`:** `git diff origin/main..HEAD -- engine engine.properties` = **0 righe**; `engine/` fermo a `31ca700a22961fd754039b8b94b7e4f98695a6f6` (R34) con working tree pulito.
- **Schemi Room (`core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/`):**
  - `7.json`, `8.json`, `9.json`, `10.json`: `git diff origin/main..HEAD` = **0 righe** ciascuno (identici a `origin/main`).
  - `11.json`: `git diff d64553d..HEAD` = **0 righe** (identico a `d64553d`).
- **Nomi `@Test` aggiunti/rinominati in `ba782dd` (tutti `< 50` caratteri, max 40):**
  - `clearHistoryBeforeFirstPutDropsChat` (35)
  - `deleteAllBeforeFirstPutDropsChat` (32)
  - `otherAppClearKeepsPendingNewChat` (32)
  - `failedInsertAppFinishKeepsNewerLast` (35)
  - `summaryReplyAloneNeverRenewsCopy` (32)
  - `compactedHistoryCorrectsFileTokens` (34)
  - `missingCopyHealsBeforeIncompatibleModel` (39)
  - `noVerifiedModelReturnsNotReadyOnOriginal` (40)
  - `freeOnlyPicksFreeOpenRouterFromCatalog` (38)
  - `fromAppsViewModelMarksExpiredByClock` (36)
  - `detailRefreshUpdatesExpiredByClock` (34)
- **Segreti e SEC-35:** scansione sul delta `4737d76..ba782dd` (`gsk_`, `AIza`, `sk-or-`, `sk-ant-`, `BEGIN PRIVATE`, `xoxb-`, `ghp_`) = **0 occorrenze**; unici `Log.` aggiunti in `src/main` sono i 2 `Log.w` SEC-35 di `AssistChatStore.discard()`; `local.properties` mai letto né stampato.
- **Gradle / runtime / dispositivo:** **NV** (non eseguito in questa verifica, come da istruzioni).
