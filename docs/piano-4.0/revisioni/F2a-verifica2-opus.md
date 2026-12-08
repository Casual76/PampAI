# Verifica indipendente F12.pampai.2a — Giro 2, critico #1 (Opus)

- **Ramo:** `f12/2a-contesto-storia-prompt` · **commit verificato:** `9083da84bb93fb64b4ea44f37e5ad9dab8459835` · **genitore:** `0d7efb902d935dee9b55357eebdaad2ce3358f23`
- **Letti:** i verbali del Giro 1 (`F2a-verifica1-opus.md`, `F2a-verifica1-neon.md`), l'intero `git diff 0d7efb9..9083da8` (16 file) e, dove serviva il contesto, `AssistantEngine.answer` per intero (catch e `finally`), `answerLocally`, `estimateContext`, `ConversationsRepository.branch`/`saveExchange`, `PromptBuilder`, `ContextMeter`, `DispatchAudit`, `RuntimeBudgetCoordinator.foreground`/`helper`, `AssistantSettingsViewModel`, `PampaiSettingsStore`. Dell'engine R35: `Conversation.kt` (campi di `Conversation`, `Exchange`, `HistorySummary`), `AiOrchestrator` (`prepareUserTurn`, `initialMessages`, `sentTurn`, `specsFor`, `previewRequest`), `AiRouter.turnContext`, `Tools.kt` (`ToolRegistry`), `ModelRouting`, `AiFreeOnly`, `AiDefaults`, `FluidUntrusted`, `AiAssistWriting.newFence`, `AiKeyVerifier.VerifyResult`.
- **Gradle NV · dispositivo NV.** Sola lettura su codice e prove: nessun file di produzione o di prova toccato. `local.properties` e segreti mai letti. La suite `--rerun` su `9083da8` gira in parallelo sulla Cloud VM: il suo esito non è qui.

---

## 1. Controlli meccanici

| Controllo | Esito |
|---|---|
| `git diff --check 0d7efb9..9083da8` | pulito (exit 0) ✔ |
| gitlink `engine/` | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (anche `git -C engine log -1`) ✔ |
| `engine.properties`, `docs/piano-4.0/piano.md`, `schemas/…/7.json..13.json` | fuori dal diff, invariati ✔ |
| Nomi dei 10 nuovi `@Test` (tutti < 50) | `untrustedFallbackHidesFilenameAndKeepsFence` 43 · `stripMemoryHandlesMultilineAndUserPrefix` 40 · `fencedErrorNeverPollutesCachedBranch` 36 · `duplicateAttachmentsAndMissingLastFile` 38 · `ramCacheReleasesOldAttachmentBytes` 34 · `routerServedModelsBoundPerRouterAndHelper` 41 · `lockscreenKeepsUnlockedStateAndHidesFiles` 41 · `uninstalledAppToolsFilteredAcrossReload` 39 · `verifyNewKeyKeepsExplicitThinking` 33 · `customModelKeepsAutomaticThinking` 33 ✔ |
| Compilabilità (firme e import reali) | **9 su 10 compilano** (controllati costruttori, parametri con nome, import ed estensioni: `SourceGrant` a 11 argomenti, `HistoryHarness(holder, catalogue, providerId, store)`, `RuntimeBudgetCoordinator(BudgetLedger, db)` pubblico, `foreground(policy, purpose = "chat")`, `helper` senza lease, `ModelInfo`, `PendingAttachment`, `MessageEntity.role: String`, `ExchangeCodec.MAX_EXCHANGE_JSON_BYTES`/`refs` pubblici, `Message.Assistant(raw, rawProvider)`). **`verifyNewKeyKeepsExplicitThinking` non compila** → **B-02** |

## 2. Esito per punto

### 2.1 B-01 / B1 — `copyConversation` e `dropUncommitted` (`AssistantEngine.kt`)

- `copyConversation` (`:1063`) copia **tutti** i campi di `Conversation` dell'engine R35: `exchanges`, `lastToolRound`, `lastGroups`, `lastToolNames`, `loadedGroups`, `loadedCategories`, `loadedTools`, `summary`, `lastActivityMillis`, `provider`. Ho confrontato con `Conversation.kt:92-139`: non manca niente. `Exchange` e `HistorySummary` sono `data class` immutabili, quindi la copia superficiale dei contenitori basta ✔.
- Si usa la copia in `answer()` (`:431`), `answerLocally()` (`:948`, copia + `releaseOldAttachments` + pubblicazione di un oggetto nuovo) ed `estimateContext()` (`:1228`). Con `grep` ho cercato altre mutazioni sul posto di un `cached.conversation`: non ce ne sono (le altre 5 occorrenze di `memoryConversations` sono `remove`). Dopo la pubblicazione nessuno muta più l'oggetto in cache. L'unica eccezione è il `finally`, che dopo `keepCached` fa un `dropUncommitted` già idempotente (size == base, nessuna scrittura) ✔. Questo chiude anche NB-04 (CME in `estimateContext`).
- `dropUncommitted(used, turnBase)` ora gira **senza condizioni** nei 4 catch (`:772`, `:781`, `:801`, `:811`), prima di qualsiasi decisione su fence o chiusura, e di nuovo nel `finally` (`:819`, protetto da `turnBase >= 0`). Il successo azzera `turnBase = -1` subito dopo il commit (`:674`), quindi il `finally` non tocca mai uno scambio salvato ✔. Il ramo `TurnPrivacyInvalidated` (`:754`) non ha `dropUncommitted` nel catch, ma rimuove la voce e il `finally` pulisce la copia ✔.
- Fenced: in tutti i rami `memoryConversations.remove(cid)` e `closeFailed(..., used.takeUnless { fenced || locked })` → `keepCached(turn, null)` non fa nulla. Annullamento: `if (!fencedCancel && !locked) keepCached(...)` ✔.
- Il secondo scenario di B-01 (versione vuota scartata, `closeCancelledTurn == false`) è chiuso per costruzione: la voce in cache, mai mutata, resta sulla foglia di prima, che è proprio quella su cui si attacca la domanda dopo ✔.
- Nuove corse o regressioni: nessuna sul piano della correttezza o della privacy. Una piccola nota di efficienza in NB-A.

### 2.2 B2 / NB-09 — telefono bloccato

- `branch(..., locked = true)` (`ConversationsRepository.kt:688-692`) restituisce gli scambi con `attachments = emptyList(), messages = emptyList(), fence = null` e `summary = null`, **prima** di leggere `exchange_records` e prima di `lastParts`. Zero allegati letti da disco, zero mandati al modello ✔.
- `conversationTitle = if (locked) null else …` (`:543`) ✔.
- Con `locked` vengono saltati `setLoadedGroups`/`setLoadedTools` (`:657`) e `saveBranchSummary` (`:665`). Al successo `memoryConversations.remove` (`:694`), sui fallimenti `used.takeUnless { … || locked }`, sull'annullamento `!locked` ✔. Lo scambio bloccato viene comunque salvato in `exchange_records` (domanda e risposta da bloccato, senza ricordi): è corretto, perché il turno sbloccato dopo lo rilegge da Room.
- `rebuild(locked = true)` ricarica `stored.loadedGroups`/`loadedTools`, ma li filtra sul registry ridotto del lockscreen: niente strumenti di app collegate ✔.

### 2.3 B3 / NB-08 — `RouterServedModels`

- La chiave è `provider|router|model`, sia in `note` sia in `allows` (`DispatchAudit.kt:33-42`) ✔.
- `openrouter/free` registra solo `AiFreeOnly.isFree(model, catalogue)`: suffisso `:free`, router dei gratuiti o prezzo 0 nel catalogo. Senza catalogo si ammette solo `:free`, che è la scelta prudente ✔. `AiDefaults.OPENROUTER_FREE_ROUTER` e `AiFreeOnly.isFree(String, ModelCatalogue?)` esistono in R35 con questa firma ✔. `ModelCatalogue` arriva da `dev.antigravity.fluidengine.ai.provider.*` ✔.
- `helper(...)` aggiunge `+ RouterServedModels()` al proprio contesto (`RuntimeBudgetCoordinator.kt:292`), con la stessa forma di `foreground` (`:111`). `audited.served()` e `beforeAttempt` leggono il contesto corrente, quindi padre e helper restano isolati in entrambe le direzioni ✔.

### 2.4 NB-01 / NB-02 / N1 — `PromptBuilder` e la rimozione dei ricordi

- L'engine mette il contesto come suffisso **esatto** della parte 0 del messaggio utente del turno: `ContentPart.Text(question + notes + AiPrompts.turnContext(lang, ctx))` (`AiOrchestrator.kt:1151`). `sentTurn` lo lascia all'indice 0 e `trimForContext` non lo tocca. Quindi `endsWith(AiPrompts.turnContext("it", rawTurnContext))` vale nel flusso reale, e lo stesso `trim()` di `turnContext` agisce da tutte e due le parti ✔.
- La rimozione avviene solo su `messages[0]` se è `Message.User`, e solo su `partIndex == 0`. I `Message.User` secondari (file portati dagli strumenti) restano intatti ✔.
- Se il suffisso non corrisponde, si ripiega sull'ultima intestazione `it`/`en` (`contextHeaders`). Senza intestazione non si cancella niente. È sparita la scorciatoia `startsWith(MEMORY_HEADER)`, e `stripMemoryFromTurnContext` taglia un testo senza intestazione solo se è un contesto nudo che comincia con `Adesso:`, e lo chiama solo il motore su `buildTurnContext` ✔.
- `memoryBody` antepone `- ` alle righe che, dopo il trim, sono uguali a `MEMORY_HEADER` o a un'intestazione `it`/`en` del contesto. Un ricordo multilinea non può più spostare `lastContextHeaderEnd` ✔. I campi del contesto restano `oneLine` ✔.

### 2.5 N2 — `interpretImages` con `modelPolicy.helper`

Converte `ex.attachments` e le `ContentPart.Image` dentro ogni `Message.User` di `ex.messages` (`:437-448`), sulla copia e non sulla cache ✔.

### 2.6 Gli altri rilievi chiusi

| Rilievo | Verifica | Esito |
|---|---|---|
| NB-03 | `saveExchange` passa `untrusted = exchange.fence != null` e il ripiego testuale senza riferimento omette il nome. `branch` decodifica con `if (record.fence != null) null else ref.displayName`. Anche `releaseOldAttachments` omette il nome se `ex.fence != null` | ✔ |
| NB-05 | `saveAndVerify` legge `keepExplicit` (EXPLICIT, oppure legacy `null && !thinkingAuto`) prima di `applyModelStyle` e poi ripristina `current.thinking`, catturato sotto `styleLock` prima della scrittura | ✔ |
| N3 / `setThinkingAuto` | ora dentro `styleLock.withLock` | ✔ |
| N3 / «Su misura» | `saveModelStyle`: se lo stile non era mai stato scelto, con `thinkingChoice == null && thinkingAuto` scrive `setThinkingAuto(true)` (→ `ThinkingChoice.AUTO`). La scelta di uno stile passa da `applyModelStyle` → `useStyleThinking`, quindi non viene toccata | ✔ |
| NB-07 / N5.3 | `copyConversation` filtra gruppi, categorie, strumenti e `lastToolNames` sul catalogo corrente; `PromptContext` filtra `loadedCategories`/`loadedTools`. I gruppi di casa sono `enum` (`PampaiGroup`/`PampaiCategory`), quindi il filtro per uguaglianza è stabile | ✔ |
| NB-10 | `releaseOldAttachments` sugli scambi non ultimi, prima di pubblicare in cache (successo e `answerLocally`) | ✔ |
| N4 | `fromPreview` usa `preview.contextWindow`, che l'engine calcola sul `ready` del giro, quindi giusto anche dopo il failover allo stadio 1. Mai una finestra per gli id `openrouter/…`. `estimateContext` usa `preferReader`. `ContextMeter.toolSpecs` aggiunge strumenti cercati e `cerca_strumenti` come `AiOrchestrator.specsFor` (`:1260-1285`) | ✔ |
| N5.1 | `ExchangeCodec.encode` toglie i `raw` residui una volta sola, prima di accorciare i `ToolResult`. `trimToolContent` conserva `</tool-…>`. Il sigillo è esadecimale (`AiAssistWriting.newFence`: 6 byte `%02x`) e la regex `</[a-z]+-[0-9a-f]+>` lo riconosce. C'è una guardia contro il ciclo infinito (`shorter.length >= content.length → null`) | ✔ |
| N5.2 | `saveBranchSummary` solo se `summary != summaryBefore` (`HistorySummary` è una `data class`, quindi conta l'uguaglianza strutturale) | ✔ (vedi NB-A) |

---

## 3. Rilievi

### BLOCCANTI

**B-02 · `ThinkingChoiceWiringTest.verifyNewKeyKeepsExplicitThinking` non compila.**
- **Dove:** `feature-assistant/src/test/kotlin/.../settings/ThinkingChoiceWiringTest.kt:128`, cioè `… returns dev.antigravity.fluidengine.ai.keys.VerifyResult.Ok(geminiCat)`.
- **Perché:** nell'engine R35 (`engine-ai/.../keys/AiKeyVerifier.kt:34`) `VerifyResult.Ok` è `data class Ok(val catalogue: ModelCatalogue, val keyInfo: OpenRouterKeyInfo?, val chosenDefault: String?, val chosenIsFree: Boolean)`. I parametri non hanno valori di default e non c'è un costruttore secondario né una fabbrica. Kotlin rifiuta la chiamata («No value passed for parameter 'keyInfo' / 'chosenDefault' / 'chosenIsFree'»). Le altre prove del modulo lo chiamano sempre con 4 argomenti (`ModelStyleWiringTest.kt:196`: `VerifyResult.Ok(groq, null, "openai/gpt-oss-20b", chosenIsFree = true)`).
- **Conseguenza:** `:feature-assistant:compileDebugUnitTestKotlin` fallisce. Tutta la suite di `feature-assistant`, non solo questa prova, non può essere verde su `9083da8`. La correzione NB-05 resta quindi **senza prova eseguita**.
- **Correzione:** `VerifyResult.Ok(geminiCat, null, null, chosenIsFree = true)`. Poi verificare che la prova sia **discriminante**: GROQ è già verificata con i modelli di default e FAST è salvato solo con `setModelStyle` (senza applicare i modelli). Se `AiModelStyles.current(current, GROQ, cat)` restituisce `null`, `customBefore` diventa vero, `applyModelStyle` non viene chiamato e `HIGH` resta anche senza la correzione. Controllo consigliato: togliendo `if (keepExplicit) settingsStore.setThinking(current.thinking)` la prova deve fallire. Se non fallisce, preparare GROQ con i modelli di FAST, oppure togliere GROQ dalle verificate.

### NON BLOCCANTI

**NB-A · Un riassunto nato in un turno fallito non arriva più su Room.** `AssistantEngine.kt:624, 667`. L'engine scrive il riassunto all'inizio della domanda che non ci sta, e lo tiene anche se la domanda fallisce (`Conversation.kt:131-135`). Su un fallimento non fenced, `keepCached(used)` mette in cache la copia con il riassunto nuovo, mai salvato. Al turno riuscito dopo, `summaryBefore` è già quel riassunto, `summary == summaryBefore` e `saveBranchSummary` viene saltato. Su disco resta il riassunto vecchio, o nessuno, finché non serve riassumere di nuovo. Dopo un riavvio l'orchestratore rifà il riassunto: una chiamata in più e la cache del fornitore persa. Non ci sono problemi di correttezza né di privacy (il riassunto copre solo scambi già salvati). Correzione: confrontare con il riassunto **salvato su Room** per il ramo, non con quello all'inizio del turno, oppure tenere in `CachedConversation` un indicatore `summaryPersisted`.

**NB-B · `fencedErrorNeverPollutesCachedBranch` non riproduce il meccanismo di B-01.** Nel turno 2a lo stream lancia l'eccezione **prima** che l'orchestratore aggiunga lo scambio, quindi `cachedConv.exchanges.size == 1` sarebbe vero anche con il codice del Giro 1. Nel turno 2b (`TurnPrivacyInvalidated`) la voce veniva già rimossa anche prima (`:757`), e dopo il 2b non si controlla `cachedConv.exchanges.size`. La prova controlla la rimozione della voce fenced, ma non il caso «scambio già aggiunto, poi errore fenced fuori da `TurnPrivacyInvalidated`» (eccezione Room in `turnPrivacy.commit`, annullamento durante `saver.cancelAndJoin`), né la versione scartata (`closeCancelledTurn == false`) su un turno non fenced. Consiglio: dopo il turno 2b aggiungere `assertEquals(1, cachedConv.exchanges.size)`, più una prova che fa fallire il commit dopo lo stream (per esempio con un DAO finto che lancia in `saveExchange`) e una con annullamento e scarto della versione, seguite da «Rigenera».

**NB-C · Stessa prova (B-02), quando compilerà.** Vedi sopra: va confermato che sia discriminante.

**NB-D (nota).** Il filtro di `copyConversation` confronta per uguaglianza. I gruppi di casa sono `enum` e restano stabili. I gruppi delle app collegate, se vengono ricostruiti come oggetti nuovi a ogni rinnovo del catalogo, escono da `loadedGroups`/`lastGroups` della copia. L'effetto è solo una cache dei fornitori persa e una riapertura via ricerca, senza rischi. Va bene così, ma se succede spesso conviene il filtro per `id` (`registry.group(it.id)`) come in `rebuild`.

---

## 4. Verdetto

Le correzioni di produzione del Giro 2 chiudono **tutti** i rilievi del Giro 1 (B-01/B1, B2, B3, NB-01…NB-10, N1…N5) in modo corretto. Non vedo regressioni né nuove corse: la copia dei contenitori isola la cache da ogni mutazione sul posto, `dropUncommitted` gira senza condizioni, i percorsi fenced e bloccati non sporcano `memoryConversations`, il blocco non legge allegati e non sovrascrive lo stato sbloccato, e `RouterServedModels` è legato al router e isolato dall'helper.

Resta però **B-02**: una delle 10 nuove prove (`verifyNewKeyKeepsExplicitThinking`) non compila contro l'engine R35, quindi la suite di `feature-assistant` su `9083da8` non può essere verde e la correzione NB-05 non è provata. La correzione è di una riga, più il controllo che la prova sia discriminante.

**Verdetto: `NON SI UNISCE`**, per il solo B-02. Una volta corretto (e con il `--rerun` verde sulla Cloud VM), per me il lavoro si può unire. NB-A e NB-B possono andare in coda.

Gradle NV · dispositivo NV.
