# Rapporto F12.pampai.2a — L'IA che lavora meglio: contesto in coda, conversazione intera, prompt nuovo, ricerca strumenti, PA-12 e contatore

- **Ramo:** `f12/2a-contesto-storia-prompt` (da `46b981f`, brief `docs/piano-4.0/F2a-brief.md`)
- **Submodule `engine/`:** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (Fluid Engine R35, **non modificato**)
- **Database Room:** `v13 → v14` (`AutoMigration(from = 13, to = 14)`), `7.json..13.json` **immutati** (identityHash e SHA-256 bloccati da `Migration13To14Test`)
- **Ambiente:** Cloud VM, worktree `/home/builder/worktrees/pampai-f12-2a`, Gradle solo via `gradle-slots`, `--max-workers=2`

---

## 1. Scelte tecniche

### 1.1 Prompt fermo e contesto in coda (`prompt/PromptBuilder.kt`)
- `PromptBuilder.build(p)` ora restituisce `BuiltPrompt(system, turnContext)`; `buildSystem(p)` e `buildTurnContext(p)` separati.
- **Prompt di sistema** riscritto dalla bozza corta di F9.2: niente `modello_avanzato`; una sola regola su strumenti e ragionamento («spiegare, scrivere, tradurre, il codice, ragionare: lo fai tu, senza strumenti; gli strumenti servono per i dati che non puoi sapere»), al posto delle due in contraddizione; nessuna parola urlata (anche i segnaposto dei chip ora sono minuscoli: `[[apri:app]]`…); `apri_categoria`/`apri_sottocategoria` per le aree di PampAI e `cerca_strumenti` per le altre app e i connettori; regole su conti (strumenti di calcolo), **risultati tagliati** (dirlo e restringere), **fonti** (solo quelle date da strumenti o utente); **tre esempi** brevissimi; **una riga per ogni app collegata** coi verbi del mestiere (`MountedCatalog.reachableApps`), vuota da bloccato; modalità testo/voce, superficie, azioni e numero di passaggi restano nel sistema (sono fissi nella conversazione).
- Il sistema **non dipende** da ora, schermo, allegati, ricordi, categorie/strumenti aperti, titolo, plugin, chat temporanea, telefono bloccato: tutto in `AskInput.turnContext` (`Adesso:`, `Schermo:`, `Allegati:`, `Categorie gia' aperte:`, `Strumenti gia' caricati:`, `Conversazione:`, `Plugin scelto dall'utente:`, nota chat temporanea, nota telefono bloccato) e, **per ultimo**, il blocco dei ricordi sotto l'intestazione fissa `PromptBuilder.MEMORY_HEADER`. I campi di una riga sono resi su una riga sola (un titolo o un nome di file con a capo non può fingere l'intestazione dei ricordi).
- `PromptBuilder.stripMemoryFromTurnContext(text)` toglie in modo deterministico la sezione ricordi sia dal contesto nudo sia dalla domanda già partita (`question + AiPrompts.turnContext(...)`): cerca l'intestazione solo dopo l'**ultima** riga di contesto dell'engine, quindi una domanda dell'utente che ne copia il testo resta intera. `PromptBuilder.stripMemory(messages)` la applica ai testi di ogni `Message.User`.

### 1.2 Conversazione intera, Room v14 e igiene dei ricordi
- **`exchange_records`** (`db/LongHistory.kt`): una riga per risposta (`messageId` PK, FK `ON DELETE CASCADE` → `messages(id)`, `conversationId` indicizzato, `messagesJson`, `fence`). Tabella separata: `messages` resta leggera per `observeAll`/`CursorWindow`.
- **`branch_summaries`**: PK `coveredMessageId` (la risposta dell'ultimo scambio coperto: il cammino radice→nodo è unico, quindi il riassunto è legato al **ramo**), FK `ON DELETE CASCADE` → `messages(id)` e `conversations(id)`, `conversationId` indicizzato, `text`, `exchanges`, `lastAtMillis`, `lastQuestion`, `byModel`.
- **`conversations.loadedToolsJson`** (`DEFAULT NULL`) con `ConversationDao.setLoadedTools` (scritto solo se cambia), come `loadedGroupsJson`.
- **`ExchangeCodec`** (politica § 2.2): ogni immagine/documento dell'utente diventa `{"kind":"attachmentRef","attachmentId":…,"displayName":…}` legato alla riga di `attachments` della stessa domanda (abbinamento per tipo + dimensione, a parità per nome); una parte binaria senza riga diventa `AiPrompts.attachmentEarlier` — **mai byte né base64**. `Message.Assistant.raw` oltre 4.096 caratteri non si salva (restano testo, chiamate e `thoughtSignature`). Tetto `MAX_EXCHANGE_JSON_BYTES = 131_072` (UTF-8): si dimezzano via via i `ToolResult` più lunghi tenendo intere le coppie chiamata/risultato; se non basta `messagesJson = null` (replay su domanda + risposta).
- **Rilettura** (`ConversationsRepository.branch`): scambi del cammino (privati `private`/`research`/`privacy_invalidated` esclusi come prima), `messages` e `fence` da `exchange_records`; per gli scambi **non ultimi** il riferimento diventa direttamente la riga `attachmentEarlier` senza aprire il file; per l'**ultimo** si rilegge il file da `attachments.path` (ripiego sulla riga di testo se manca). `replayFileBytes` (interno) conta i byte riletti, usato dalle prove. Il riassunto caricato è il più avanzato fra quelli legati alle risposte del cammino, valido solo se copre esattamente quegli scambi (`exchanges == indice+1`, stessa domanda); `lastAtMillis` viene riallineato all'ora su disco dello scambio coperto, così `HistoryCompactor.covered` lo accetta.
- **`exchanges(..., limit = Int.MAX_VALUE)`**: niente più tetto di 8 (anche in `replayContext` e `AssistantEngine.rebuild`).
- **Pulizia esplicita** (oltre alla cascata) in `discardVersion`, `delete`, `deleteAll` (e quindi `deleteTemporary`).
- **Igiene ricordi (PA-09 / D4 = B / C3)** in `AssistantEngine.answer`: **subito dopo** `askWithRequestPreview` lo scambio nato nel turno passa da `stripTurnMemory` (PRIMA del commit in Room e PRIMA di `memoryConversations`). Il blocco ricordi c'è solo nel contesto della domanda di adesso; non finisce mai in `exchange_records`, nei turni rigiocati né nel riassunto (che peraltro legge solo domanda, risultati e risposta). Una revoca C3 o un'esclusione spariscono da tutti i messaggi dalla domanda dopo; un ricordo dimenticato a mano resta visibile (D4 = B) solo nel contesto della chat aperta e sparisce alla chiusura/riapertura.
- **Salvataggio al commit** (stessa transazione della risposta): `setLoadedGroups`, `setLoadedTools`, `saveExchange` (mai per un turno privato) e `saveBranchSummary` (solo se `HistoryCompactor.covered > 0` e se il cammino su disco ha gli stessi scambi della conversazione in memoria, nello stesso ordine; se no l'engine lo rifà alla ricostruzione).
- **`memoryConversations`** resta (campo privato, `conversation` invariato per la reflection di `OrdinaryTurnPrivacyTest`/`MemoryClassificationIntegrationTest`): la conversazione in RAM si **riusa** quando `leafId == started.historyLeafId` (messaggi come partiti, riassunto, `lastToolNames` per la cache degli schemi), altrimenti `rebuild` ricostruisce il ramo esatto (scambi + record + riassunto del ramo + `loadedGroups` + `loadedTools`). Un turno che non arriva al commit non lascia il suo scambio in RAM (`dropUncommitted`); dopo il commit non lo si toglie più.
- **Da bloccato** (scelta prudente, non nel brief): la storia rigiocata resta domanda/risposta (niente traffico strumenti né riassunti di turni sbloccati, che potrebbero contenere dati personali o nomi delle app collegate), come prima della storia lunga.

### 1.3 Ricerca strumenti differita, router di casa, `PreRouter` e `skipRouter`
- `PampaiCategory.DISPOSITIVO.hint` ora cita «email».
- `RegistryHolder.build`: tutti i gruppi delle app collegate sono `deferred`; `searchTerms` per ogni gruppo remoto = parole del mestiere del dominio (`TRADE_WORDS`: `cv`, `meteo`, `bus`, `store`, `convert`, `mail`, `archive`, `notes`, `fy`) + parole del gruppo (`GROUP_WORDS`: `giornaliero` → giorni/domani/weekend, `orario`) + `appLabel` + `domain` + vocabolario; per ogni `PampaiGroup` le parole d'uso quotidiano (`HOME_WORDS`, con `email`, `mail`, `posta` in `CONTATTI`).
- `ariaRouter`: `groups = registry.homeGroups`, `defaultGroups = [ARIA] ∩ homeGroups`, `categories = registry.categories` (solo casa).
- `MountedCatalog`: `summary` (aree di casa), `reachableApps` (una riga per app, `TRADE_LINES` o la riga dell'app), `deferredSummary`, `deferredCategories`, `capabilities` (per `aiuto`). `lockscreen` senza app (`reachableApps` vuoto).
- `LockscreenPolicy.restrict`: `deferred = emptySet()`, `searchTerms` filtrati ai gruppi ammessi.
- Plugin cercato in `categories + deferredCategories` (motore e selettore dei plugin in `ChatViewModel`).
- `PreRouter.Verdict.named` (per .18): una regola per app col suo nome (`appNames`: il nome intero e, se distintivo, senza «Fluid»/«Pampa»); il gruppo dell'app nominata si apre subito anche col verdetto incerto.
- `AssistantEngine.initialGroups`: `skipRouter = requestRegistry.searchable`; verdetto sicuro → `preselected = pre + nominata + plugin`, `routerHint = ∅`; incerto con `skipRouter` → `preselected = nominata + plugin` (o null), `routerHint = plugin` (i quattro gruppi in gara **non** passano: agisce il precaricamento BM25); incerto senza `skipRouter` → suggerimento al router di casa filtrato su `homeGroups`.

### 1.4 PA-12 e `keepTurnModel` dietro i router
- `ThinkingChoice { EXPLICIT, STYLE, AUTO }` in `PampaiSettings` (`thinking_choice`, null per chi non ha mai scelto dopo la 2a) con `markThinkingExplicit()`, `useStyleThinking()` e `setThinkingAuto(auto)` che la scrivono.
- `ThinkingPolicy.resolve` (pura): conversazione (`modelPolicy.effort`) > esplicita (`EXPLICIT`, o `thinkingAuto` spento salvato prima) > stile (`AiModelStyles.thinking`, se scelto e non «Automatico») > euristica (`ThinkingPolicy.heuristic`). Corregge il bug `request.modelPolicy == null && !thinkingAuto`.
- `AssistantSettingsViewModel.setThinking` → `markThinkingExplicit`; `applyModelStyle` → `useStyleThinking` (azzera l'esplicito); `setThinkingAuto(true)` → `AUTO`. Anche il composer (`ChatViewModel.setThinking`) marca la scelta esplicita.
- `RouterServedModels` (elemento del contesto installato da `RuntimeBudgetCoordinator.foreground`, con ripiego locale in `audited`): `audited` annota il `servedModel` degli stream/risposte dietro un router; `audited` e l'`Adapter` del bilancio ammettono il modello servito **solo** se il modello scelto è un router (`ModelRouting.isRouter`), stesso servizio, e il modello è stato davvero servito in questa domanda; i modelli concreti restano blindati; `FreeOnlyGuard` continua a controllare ogni invio (un servito a pagamento non parte).

### 1.5 Contatore (`ContextMeter`, P-09, PA-02)
- Bozza: `AssistantEngine.estimateContext` costruisce l'`AskInput` vero (stesso sistema, stesso `turnContext`, storia in RAM o riletta, gruppi, `skipRouter`, allegati e ripiego) e chiama `orchestrator.previewRequest`; `ContextMeter.fromPreview` maschera la finestra dei router.
- Primo invio: `askWithRequestPreview` pubblica `TurnContext(conversationId, ContextMeter.fromPreview(...))` sul payload vero del giro 1.
- Completamento: `ContextMeter.fromResult(result, estimate)` con `lastCallUsage`, `lastCallModel` e `lastCallContextWindow` (null se l'ultimo modello è un router); ripiego `estimate + answer`. Tolta l'intercettazione manuale in `usageSink`.
- `ContextMeter.parts/estimate` usano `HistoryCompactor.replay` (storia lunga) di serie.

---

## 2. File toccati

### `:core-assistant`
- **Creati:** `db/LongHistory.kt` (entità, DAO, `ExchangeCodec`, `AttachmentRef`), `runtime/ThinkingPolicy.kt`, `schemas/…/14.json`; prove `db/Migration13To14Test.kt`, `db/ExchangeCodecTest.kt`, `runtime/HistoryHarness.kt`, `runtime/LongHistoryEngineTest.kt`, `runtime/TurnPromptEngineTest.kt`, `runtime/RouterKeepTurnModelTest.kt`, `runtime/ThinkingPolicyTest.kt`, `settings/ThinkingChoiceStoreTest.kt`, `tools/DeferredCatalogTest.kt`.
- **Modificati:** `db/PampaiDatabase.kt`, `db/ConversationsRepository.kt`, `prompt/PromptBuilder.kt`, `prompt/PreRouter.kt`, `runtime/AssistantEngine.kt`, `runtime/ContextMeter.kt`, `runtime/DispatchAudit.kt`, `runtime/RuntimeBudgetCoordinator.kt`, `runtime/LockscreenPolicy.kt`, `settings/PampaiSettingsStore.kt`, `tools/PampaiCatalog.kt`, `tools/RegistryBuilder.kt`; prove `prompt/PromptBuilderTest.kt` (riscritta), `tools/RegistryHolderTest.kt`, `db/MigrationsTest.kt`, `db/Migration12To13Test.kt` (`>= 13`).

### `:feature-assistant`
- **Modificati:** `settings/AssistantSettingsViewModel.kt`, `chat/ChatViewModel.kt`.
- **Creati:** `settings/ThinkingChoiceWiringTest.kt`.

### `:app`
- Nessuna modifica.

---

## 3. Schema Room v14

- `PAMPAI_DB_VERSION = 14`, `AutoMigration(from = 13, to = 14)`; `14.json` identityHash `33b6f441acfc69e010ff2ea26139177a`, SHA-256 `f166dc2a7fcd66c7d960511a59ac8dba6f4401167a93a31f80b2f190b3a1b450`.
- `exchange_records(messageId INTEGER PK NOT NULL, conversationId INTEGER NOT NULL, messagesJson TEXT, fence TEXT, FK messageId → messages(id) ON DELETE CASCADE)`, indice `index_exchange_records_conversationId`.
- `branch_summaries(coveredMessageId INTEGER PK NOT NULL, conversationId INTEGER NOT NULL, text TEXT NOT NULL, exchanges INTEGER NOT NULL, lastAtMillis INTEGER NOT NULL, lastQuestion TEXT NOT NULL, byModel INTEGER NOT NULL, FK coveredMessageId → messages(id) ON DELETE CASCADE, FK conversationId → conversations(id) ON DELETE CASCADE)`, indice `index_branch_summaries_conversationId`.
- `conversations.loadedToolsJson TEXT DEFAULT NULL`.
- `13.json` bloccato: identityHash `9ff64085fbbcc282ac6d482bdb0de850`, SHA-256 `c0cb641388bd81d72f4e81fd8443e3142c590489b2a94285c7224e0d0a79db8b` (e `7..12.json` come prima).
- `Migration13To14Test`: DB v13 popolato → v14 con `runMigrationsAndValidate`, righe intatte, colonna nuova NULL, FK e indici attesi, `PRAGMA foreign_key_check` vuoto, `PRAGMA integrity_check = ok`, cascata da `messages` su entrambe le tabelle e da `conversations` su `branch_summaries` (anche via Room), `@Upsert` senza duplicati.

---

## 4. Stima dei gettoni del prompt di sistema

`HistoryCompactor.estimateTokens` (3,5 caratteri a gettone), aree di casa reali di PampAI + sette app collegate tipiche (ClasseViva, Weather, Transit, Convert, Store, Fluidify, Mail), misurate da `PromptBuilderTest`:

| Variante | Caratteri | Gettoni stimati |
|---|---:|---:|
| Testo, 7 app collegate | 3.874 | **1.106** |
| Voce, 7 app collegate | 3.896 | **1.113** |
| Testo, nessuna app collegata (o da bloccato, senza l'elenco) | ~3.329 | ~951 |

Tetto `< 1.300` verificato da `PromptBuilderTest.prompt di sistema sotto i 1300 gettoni`.

---

## 5. Prove (§ 6 del brief)

| Requisito | Prova |
|---|---|
| Prompt < 1.300, senza `modello_avanzato`, senza contraddizioni, senza maiuscole urlate, `cerca_strumenti`/`apri_categoria`, una riga per app, zero app da bloccato | `PromptBuilderTest` (10), `TurnPromptEngineTest.lockscreenTurnNamesNoConnectedApp` |
| `Message.System` identico fra i turni (titolo arrivato, categoria aperta, ricordi nuovi) e dati in `turnContext` | `PromptBuilderTest.il prompt di sistema non cambia fra due turni`, `TurnPromptEngineTest.systemStaysWhileTurnContextMoves` |
| 10 domande + riavvio che ricorda la prima (storia identica dopo il riavvio) | `LongHistoryEngineTest.tenQuestionsAndRestartRememberTheFirst` |
| Edit / Regenerate / selectVersion: riassunti isolati per ramo; `discardVersion` pulisce | `LongHistoryEngineTest.branchSummariesStayOnTheirBranch`, `discardVersionCleansLongHistory` |
| Turno privato fuori da replay e riassunto | `LongHistoryEngineTest.privateTurnStaysOutOfReplayAndSummary` |
| Ricordo tolto prima / dopo il riassunto; revoca C3 ed esclusione a chat aperta | `LongHistoryEngineTest.memoryRemovedBeforeSummaryNeverPersisted`, `memoryRemovedAfterSummaryNeverReturns`, `revokedSourceLeavesAnOpenChatAtOnce`, `exclusionLeavesAnOpenChatAtOnce` |
| `Exchange.fence` salvato e ripristinato | `LongHistoryEngineTest.fenceSavedAndRestoredAfterRestart`, `ExchangeCodecTest` |
| PDF 10 MB + foto, chat lunga riaperta: solo riferimenti, 0 base64, righe ≤ 128 KiB, DB piccolo, PDF vecchio mai riletto | `LongHistoryEngineTest.bigPdfAndPhotoStoredByReferenceOnly` (DB di prova ~0,8 MB), `ExchangeCodecTest` |
| App remote in `deferred`, `email` in dispositivo/`CONTATTI`, plugin su app differita | `DeferredCatalogTest`, `RegistryHolderTest`, `TurnPromptEngineTest.pluginOnDeferredAppStillWorks` |
| `PreRouter` sicuro vs incerto con `skipRouter` (0 router, niente 4 gruppi, BM25); `loadedTools` in Room v14 dopo riavvio | `TurnPromptEngineTest.confidentVerdictLoadsTheAppDirectly`, `uncertainVerdictSkipsRouterAndGroups` (primo giro: `batteria, contatto_cerca, volume, apri_categoria, cerca_strumenti`), `searchedToolsSurviveRestart` |
| Banco finto: prefisso stabile (sistema + schemi + storia) e quota in cache | `TurnPromptEngineTest.fakeBenchKeepsPrefixAndCacheShare` (quota per turno 0,93–0,95; attesa ≥ 0,75) |
| PA-12: i quattro livelli, `modelPolicy` senza `effort`, passaggi esplicito → stile → Automatico | `ThinkingPolicyTest` (6), `TurnPromptEngineTest.pa12ExplicitBeatsStyleUnderModelPolicy`, `ThinkingChoiceStoreTest`, `ThinkingChoiceWiringTest` (feature) |
| `keepTurnModel` su `openrouter/free` con `servedModel` attraverso `DispatchAudit` + `RuntimeBudgetCoordinator` + `FreeOnlyGuard` (trasporto vero su server locale) | `RouterKeepTurnModelTest` (4) |
| Contatore coerente bozza / primo invio / completamento, finestra null prima della risposta su `openrouter/free`, ultima chiamata e non la somma | `TurnPromptEngineTest.meterDraftFirstSendAndCompletionAgree`, `ContextRingTest` (invariato, verde) |
| `reuseIdenticalReads`: una sola esecuzione, una sola ricevuta | `TurnPromptEngineTest.identicalReadsRunOnceWithOneReceipt` |
| `attachmentFallback` su Groq: PDF vero → testo di `AttachmentReader.fallbackText` al modello | `TurnPromptEngineTest.pdfOnGroqReachesModelAsExtractedText` |
| Migrazione `13 → 14` | `Migration13To14Test` (2), `MigrationsTest` |

### Conteggi (XML freschi, `--rerun`, dopo aver cancellato le tre cartelle `build/test-results/testDebugUnitTest`)

Comando: `:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun --max-workers=2` via `gradle-slots` (lotto `pampai-f12-2a-finale`, PASS in 201 s); tutti i 179 XML piu' recenti dell'avvio del lotto. Rispetto a `main`: +42 prove in `:core-assistant` (`LongHistoryEngineTest` 10, `TurnPromptEngineTest` 11, `RouterKeepTurnModelTest` 4, `ThinkingPolicyTest` 6, `ExchangeCodecTest` 5, `DeferredCatalogTest` 5, `ThinkingChoiceStoreTest` 1) oltre a `PromptBuilderTest` (da 1 a 10) e `Migration13To14Test` (2); +3 in `:feature-assistant` (`ThinkingChoiceWiringTest`). Nessun nome di metodo `@Test` nuovo supera i 49 caratteri.

| Modulo | Test | Falliti | Errori | Saltati | File XML |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 977 | 0 | 0 | 0 | 127 |
| `:feature-assistant` | 190 | 0 | 0 | 0 | 38 |
| `:app` | 119 | 0 | 0 | 0 | 14 |
| **Totale** | **1.286** | **0** | **0** | **0** | **179** |

---

## 6. Punti d'attenzione per i critici

- **Costo della D4 = B sulla cache:** il blocco dei ricordi esce dalla domanda salvata, quindi al turno dopo il prefisso in cache si ferma a quella domanda quando conteneva ricordi (il resto della storia resta stabile). È il prezzo voluto da PA-09.
- **Contesto di allora nella storia:** con `historyKeepsTurnContext = true` le domande vecchie tornano col loro contesto (ora, schermo, allegati, titolo), senza ricordi; da bloccato la storia rigiocata è solo domanda/risposta.
- **Riassunto legato al ramo:** un riassunto che copre solo la parte comune a due rami vale per entrambi (è corretto: il cammino comune è lo stesso); un `upsert` dallo stesso `coveredMessageId` lo può riscrivere con un testo diverso ma sugli stessi scambi.
- **Abbinamento allegato ↔ riga:** per tipo e dimensione (a parità il nome); una parte senza riga diventa testo. Gli allegati portati dagli strumenti sono già testo nello scambio (`sentTurn`).
- **`PreRouter.named`** è un'aggiunta per .18 (il nome dell'app apre subito il suo gruppo); i nomi generici («Fluid», «Pampa», «Expressive»…) non bastano da soli.
- **Precedenza PA-12 per chi aggiorna:** chi aveva `thinkingAuto` spento resta esplicito; chi aveva uno stile scelto e «Automatico» acceso ora riceve il ragionamento dello stile (stile > euristica) finché non sceglie «Automatico» di nuovo.
- **`estimateContext`** ora usa l'anteprima vera dell'engine: può chiamare il ripiego degli allegati in attesa (testo del PDF) su IO.
