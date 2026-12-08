# F12.pampai.2a · Verifica giro 2 — Critico indipendente #2 (Gemini 4 Neon)

- **Sottofase:** F12.pampai.2a (commit di correzione Giro 1)
- **Worktree:** `D:\t3-worktrees\pampai\f12-2a` (sola lettura su codice e test; nessuna modifica a file di produzione o di prova)
- **Commit verificato:** `9083da84bb93fb64b4ea44f37e5ad9dab8459835` · **Genitore:** `0d7efb902d935dee9b55357eebdaad2ce3358f23` · **Base ramo:** `46b981f`
- **Diff esaminato:** `git diff 0d7efb9..9083da8` (16 file, +851 / −80 righe), verbali Giro 1 (`F2a-verifica1-opus.md`, `F2a-verifica1-neon.md`), tutti i file di produzione e test toccati nella loro interezza e i moduli rilevanti di `engine/` R35 (`5616b73c29e1872aaee6a30436ce9ab4d1bf52db`).
- **Stato esecuzioni:** **Gradle NV · dispositivo NV** (la suite `--rerun` su `9083da8` gira in parallelo sulla Cloud VM). `local.properties` e segreti mai letti né stampati.
- **Verdetto:** **`NON SI UNISCE`** (**1 Bloccante**, **4 Non bloccanti**)

---

## 1. Sintesi

Le correzioni di produzione per tutti e tre i Bloccanti del Giro 1 (**B-01/B1**, **B2/NB-09**, **B3/NB-08**) e per i Non bloccanti richiesti (**NB-01/NB-02/N1**, **N2**, **NB-03**, **NB-04**, **NB-05/N3**, **NB-07**, **NB-10**, **N4**, **N5**) sono sostanzialmente ben progettate e coerenti.

Tuttavia il commit `9083da8` **non si può unire così com'è** a causa di **1 rilievo Bloccante**:
- **B2-1:** il nuovo test `ThinkingChoiceWiringTest.verifyNewKeyKeepsExplicitThinking` (`feature-assistant/.../ThinkingChoiceWiringTest.kt:128`) **non compila**: invoca `VerifyResult.Ok(geminiCat)` con 1 argomento su una `data class` a 4 parametri obbligatori senza valori di default (`AiKeyVerifier.kt:34`). Inoltre, anche corretta la compilazione, il test risulterebbe **vacuo** (`customBefore == true` su `GROQ` salta completamente il blocco `applyModelStyle` + `keepExplicit`).

Emergono inoltre **4 rilievi Non bloccanti**, tra cui una piccola regressione da 1 riga introdotta in `AssistantEngine.copyConversation` (**N2-1**: `lastToolNames` filtra via `ToolRegistry.BUILT_IN`, riordinando gli schemi al turno dopo un'apertura e rompendo la cache del prefisso), un gap pre-esistente in `preflightAssistantRequest` da lockscreen (**N2-2**), e tre rifiniture di efficacia sulle prove di regressione (**N2-3**).

---

## 2. Verifica punto per punto (punti 1–8)

### 2.1 Controlli meccanici (punto 1)

| Controllo | Esito | Evidenza |
|---|---|---|
| `git diff --check 0d7efb9..9083da8` e `46b981f..9083da8` | OK | Exit 0, zero anomalie whitespace/conflitti |
| Gitlink `engine/` e stato submodule | OK | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, `git -C engine status --short` vuoto |
| `engine.properties`, `docs/piano-4.0/piano.md`, `7.json..13.json` | OK | `git diff 46b981f..9083da8` vuoto su tutti i file protetti (solo `14.json` aggiunto) |
| Lunghezza dei 10 nuovi `@Test` (`< 50` caratteri) | OK | Tutti i 10 nomi tra 33 e 43 caratteri (massimo: `untrustedFallbackHidesFilenameAndKeepsFence`, 43 caratteri) |
| Compilabilità statica di codice e 10 nuovi `@Test` | **FAIL (B2-1)** | 9 test + tutto il codice di produzione compilano contro le firme reali (Kotlin 2.2.20); **`ThinkingChoiceWiringTest.kt:128` NON compila** (`VerifyResult.Ok(geminiCat)` manca di 3 parametri obbligatori) |

Elenco e lunghezza dei 10 nuovi `@Test`:
1. `ExchangeCodecTest.untrustedFallbackHidesFilenameAndKeepsFence` — 43 caratteri ✔
2. `PromptBuilderTest.stripMemoryHandlesMultilineAndUserPrefix` — 40 caratteri ✔
3. `LongHistoryEngineTest.fencedErrorNeverPollutesCachedBranch` — 36 caratteri ✔
4. `LongHistoryEngineTest.duplicateAttachmentsAndMissingLastFile` — 38 caratteri ✔
5. `LongHistoryEngineTest.ramCacheReleasesOldAttachmentBytes` — 34 caratteri ✔
6. `RouterKeepTurnModelTest.routerServedModelsBoundPerRouterAndHelper` — 41 caratteri ✔
7. `TurnPromptEngineTest.lockscreenKeepsUnlockedStateAndHidesFiles` — 41 caratteri ✔
8. `TurnPromptEngineTest.uninstalledAppToolsFilteredAcrossReload` — 39 caratteri ✔
9. `ThinkingChoiceWiringTest.verifyNewKeyKeepsExplicitThinking` — 33 caratteri (**non compila — B2-1**)
10. `ThinkingChoiceWiringTest.customModelKeepsAutomaticThinking` — 33 caratteri ✔

### 2.2 B-01 / B1 — Isolamento cache `memoryConversations` e `dropUncommitted` (punto 2)

| Controllo | File e righe | Esito |
|---|---|---|
| `copyConversation` copia tutti i contenitori mutabili in `answer()`, `answerLocally()`, `estimateContext()` | `AssistantEngine.kt:431, 948, 1063-1077, 1228` | OK (**N2-1** su `lastToolNames`) |
| Nessuna mutazione post-pubblicazione della `Conversation` inserita in `memoryConversations` | `AssistantEngine.kt:699-705, 772-820, 948-957` | OK |
| `dropUncommitted(used, turnBase)` incondizionato in tutti i catch (`ProviderAdmissionDenied`/`ProviderObserverFailure`, `CancellationException`, `AssistantFailure`, `Throwable`) e nel `finally { if (turnBase >= 0) … }` | `AssistantEngine.kt:772, 781, 801, 811, 818-820` | OK |
| Percorsi `fenced` (`requiresPrivacyFence`, `researchPrivate`, `sourcedMemoryFenced`) e `TurnPrivacyInvalidated`: rimozione da `memoryConversations`, mai `keepCached` | `AssistantEngine.kt:694-696, 757, 773-775, 782-790, 802-806, 812-815` | OK |
| Percorsi `locked`: mai `keepCached`, rimozione su commit, nessuna mutazione della copia sbloccata in cache | `AssistantEngine.kt:425-427, 694-696, 775, 790, 806, 815` | OK |
| Nessuna corsa fra `finally` e `keepCached` | `AssistantEngine.kt:781, 790, 819` (`used.exchanges.size <= turnBase` già vero prima di `keepCached`, quindi il `while` in `finally` non esegue scritture) | OK |

**Nota di regressione (N2-1):** in `copyConversation` (`AssistantEngine.kt:1068`), `lastToolNames = source.lastToolNames.filter { registry.find(it) != null }` scarta anche i built-in (`ToolRegistry.BUILT_IN`), vedi § 3.

### 2.3 B2 / NB-09 — Privacy da telefono bloccato e preservazione stato sbloccato (punto 3)

| Controllo | File e righe | Esito |
|---|---|---|
| `ConversationsRepository.branch(..., locked = true)`: uscita anticipata su `pathExchanges` con `attachments = emptyList(), messages = emptyList(), fence = null`, `summary = null`, zero letture di `exchange_records`, `branch_summaries` e file su disco (`replayFileBytes == 0`) | `ConversationsRepository.kt:684-692`; `AssistantEngine.kt:425-427, 1035-1056` | OK |
| `conversationTitle = null` e `reachableApps = emptyList()` quando `locked == true` | `AssistantEngine.kt:543, 548` | OK |
| Nessuna sovrascrittura di `loadedGroupsJson`, `loadedToolsJson` né `branch_summaries` su Room quando `locked == true` | `AssistantEngine.kt:657-670` | OK |
| Nessuna sovrascrittura di `memoryConversations` (rimozione al commit; escluso da `keepCached` nei catch) | `AssistantEngine.kt:694-696, 775, 790, 806, 815` | OK |
| Percorso `preflightAssistantRequest` / `replayContext` pre-esistente | `AssistantRuntime.kt:566-575`; `ConversationsRepository.kt:653-664` | **N2-2** (pre-esistente) |

### 2.4 B3 / NB-08 — `RouterServedModels` e isolamento `budgets.helper` (punto 4)

| Controllo | File e righe | Esito |
|---|---|---|
| Chiave `RouterServedModels` legata a `(provider, requestedRouter, model)` (`"${provider.name}|$router|$model"`) | `DispatchAudit.kt:34, 40, 42` | OK |
| Difesa in profondità `openrouter/free`: annota solo modelli gratuiti secondo `AiFreeOnly.isFree(model, catalogue)`, anche con `freeOnly` spento | `DispatchAudit.kt:33, 49, 63, 67`; verificato contro `AiModelStyle.kt:296-297` e `AiSettingsStore.kt:64` | OK |
| `RuntimeBudgetCoordinator.helper(...)` installa `+ RouterServedModels()` isolato dal padre | `RuntimeBudgetCoordinator.kt:292` (e `foreground` a `:111`) | OK |

### 2.5 NB-01 / NB-02 / N1 — `PromptBuilder.stripMemory`, `stripMemoryFromTurnContext` e `memoryBody` (punto 5)

| Controllo | File e righe | Esito |
|---|---|---|
| Rimozione esatta per suffisso `AiPrompts.turnContext(language, rawTurnContext)` sostituita con `strippedTurnContext`, applicata **solo** al primo `Message.User` (`messages[0]`) e solo a `partIndex == 0` (`ContentPart.Text`) | `PromptBuilder.kt:166-193`; `AssistantEngine.kt:552-553, 636, 1135-1142` | OK |
| Sanitizzazione `memoryBody`: ogni riga multilinea (anche da Room) che imita `MEMORY_HEADER` o `contextHeaders` (`it`/`en`) viene prefissata con `"- "` | `PromptBuilder.kt:221-232` | OK |
| Supporto `it` ed `en` in `contextHeaders` e `lastContextHeaderEnd` (verificato contro `AiRouter.kt:257-263`) | `PromptBuilder.kt:203-219` | OK |
| Nessuna cancellazione se la domanda utente inizia con `MEMORY_HEADER` o su `Message.User` secondari (allegati dei tool); contesto nudo tagliato solo se inizia con `"Adesso:"` | `PromptBuilder.kt:152-162, 172-183` | OK |

### 2.6 N2 — `modelPolicy.helper != null` su `exchange.messages` (punto 6)

| Controllo | File e righe | Esito |
|---|---|---|
| Con `request.modelPolicy?.helper != null`, `interpretImages` converte `parts`, `ex.attachments` e le `ContentPart.Image` dentro ogni `Message.User` di `ex.messages` | `AssistantEngine.kt:434-451` | OK |
| Opera sulla copia isolata `conversation` (non muta `memoryConversations`); `ImageInterpretationCache` evita doppie chiamate di rete sull'immagine condivisa tra `attachments` e `messages` | `AssistantEngine.kt:431, 449-450`; `ImageInterpretationCache.kt:16-29` | OK |

### 2.7 Chiusura degli altri Non bloccanti (punto 7)

| Rilievo | Verifica | File e righe | Esito |
|---|---|---|---|
| **NB-03** (`untrusted` senza filename fuori dal recinto) | Mascherato in tutti e 3 i punti: `ConversationsRepository.branch` (`record.fence != null`), `ExchangeCodec.encode` (`untrusted = exchange.fence != null`) e `AssistantEngine.releaseOldAttachments` (`ex.fence != null`) | `ConversationsRepository.kt:707, 774`; `LongHistory.kt:144, 234`; `AssistantEngine.kt:1090` | OK |
| **NB-04** (`estimateContext` vs mutazione concorrente) | `memoryConversations` immutabile dopo pubblicazione; `estimateContext` usa `copyConversation(cached.conversation, registry)` | `AssistantEngine.kt:431, 948, 1228` | OK |
| **NB-05 / N3** (`saveAndVerify`, `setThinkingAuto`, `saveModelStyle`) | `saveAndVerify` preserva `current.thinking` su `EXPLICIT` o legacy `(null && !thinkingAuto)`; `setThinkingAuto` sotto `styleLock`; `saveModelStyle` mantiene `AUTO` su primo «Su misura» con `thinkingChoice == null && thinkingAuto` | `AssistantSettingsViewModel.kt:142-148, 181-187, 240` | OK (produzione; test rotto **B2-1**) |
| **NB-07 / N5** (filtraggio a caldo `loadedCategories`/`loadedTools`) | Filtrati sia in `copyConversation` sia in `PromptContext` (categorie di casa + differite e `registry.find(it) != null`) | `AssistantEngine.kt:538, 549, 1067-1073` | OK (**N2-1** su `lastToolNames`) |
| **NB-10** (`releaseOldAttachments` in RAM) | Svuota `attachments` e sostituisce parti binarie con `AiPrompts.attachmentEarlier` su tutti gli scambi `0 until lastIndex` prima di salvare in `memoryConversations` (sia in `answer` sia in `answerLocally`) | `AssistantEngine.kt:699, 950, 1080-1097` | OK |
| **N4** (`fromPreview` failover, `preferReader`, `toolSpecs`) | `fromPreview` rispetta mascheramento router (`isRouter` + `openrouter/`), poi `preview.contextWindow` > `candidates` > `ready`; `estimateContext` applica `preferReader`; `ContextMeter.toolSpecs` include `loadedTools` e `searchTool` allineato ad `AiOrchestrator.specsFor` | `ContextMeter.kt:95-104, 184-203`; `AssistantEngine.kt:628, 1219` | OK |
| **N5** (`ExchangeCodec` raw residui & `</tool-…>`, `saveBranchSummary`) | Taglio dei `raw` residui `<= 4096` prima di accorciare i `ToolResult`; `trimToolContent` preserva `\n?</[a-z]+-[0-9a-f]+>\s*$` (allineato a `AiAssistWriting.newFence()` hex 12 char) con guardia anti-loop; `saveBranchSummary` chiamato solo se `summary != summaryBefore` | `LongHistory.kt:137, 153-186`; `AssistantEngine.kt:624, 666-669` | OK |

### 2.8 Qualità dei 10 nuovi test di regressione (punto 8)

- **7 test eccellenti e pienamente non vacui:** `ExchangeCodecTest.untrustedFallbackHidesFilenameAndKeepsFence`, `PromptBuilderTest.stripMemoryHandlesMultilineAndUserPrefix`, `LongHistoryEngineTest.ramCacheReleasesOldAttachmentBytes`, `RouterKeepTurnModelTest.routerServedModelsBoundPerRouterAndHelper`, `TurnPromptEngineTest.lockscreenKeepsUnlockedStateAndHidesFiles`, `TurnPromptEngineTest.uninstalledAppToolsFilteredAcrossReload`, `ThinkingChoiceWiringTest.customModelKeepsAutomaticThinking`.
- **1 test bloccante (non compila + vacuo):** `ThinkingChoiceWiringTest.verifyNewKeyKeepsExplicitThinking` (**B2-1**).
- **2 test compilabili ma parzialmente attenuati su una sotto-asserzione:** `LongHistoryEngineTest.fencedErrorNeverPollutesCachedBranch` e `LongHistoryEngineTest.duplicateAttachmentsAndMissingLastFile` (**N2-3**), oltre alla mancanza di una prova dedicata per N2.

---

## 3. Rilievi

### BLOCCANTI

#### B2-1 — Errore di compilazione (e prova vacua) in `ThinkingChoiceWiringTest.verifyNewKeyKeepsExplicitThinking`
- **File:** `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/settings/ThinkingChoiceWiringTest.kt:123-137`
- **Evidenza (compilazione):** alla riga 128:
  ```kotlin
  io.mockk.coEvery { verifier.verify(ProviderId.GEMINI) } returns dev.antigravity.fluidengine.ai.keys.VerifyResult.Ok(geminiCat)
  ```
  In `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/keys/AiKeyVerifier.kt:34`, `VerifyResult.Ok` è definito senza valori di default né costruttori secondari:
  ```kotlin
  data class Ok(val catalogue: ModelCatalogue, val keyInfo: OpenRouterKeyInfo?, val chosenDefault: String?, val chosenIsFree: Boolean) : VerifyResult
  ```
  Mancano 3 argomenti obbligatori (`keyInfo`, `chosenDefault`, `chosenIsFree`), quindi `feature-assistant:testDebugUnitTest` non compila.
- **Evidenza (prova vacua anche corretta la firma):** `setUpStores()` (`:75-77`) verifica `ProviderId.GROQ` con catalogo `[ModelInfo("openai/gpt-oss-20b", ...)]`, ma lascia `settings.chatModel(ProviderId.GROQ)` sul default (`AiDefaults.GROQ_CHAT = "qwen/qwen3.8-27b"`). In `AssistantSettingsViewModel.saveAndVerify` (`:137-141`), `AiModelStyles.current(current, ProviderId.GROQ, cat)` confronta `"qwen/qwen3.8-27b"` con `plan.chat = "openai/gpt-oss-20b"` e torna `null`, quindi `customBefore == true` e `if (!customBefore)` **non viene mai eseguito** (`applyModelStyle` non gira mai e `ThinkingLevel.HIGH` resta intatto banalmente).
- **Correzione:**
  1. Passare tutti e 4 i parametri: `VerifyResult.Ok(geminiCat, null, "gemini-2.5-flash", chosenIsFree = true)`.
  2. Allineare prima i modelli di `GROQ` allo stile `FAST` (es. `settings.setChatModel(ProviderId.GROQ, "openai/gpt-oss-20b"); settings.setDeepModel(ProviderId.GROQ, "openai/gpt-oss-20b")`) prima di `settings.setThinking(ThinkingLevel.HIGH)`.
  3. Verificare anche `assertEquals("gemini-2.5-flash", settings.current().chatModel(ProviderId.GEMINI))` così la prova fallisce se `applyModelStyle` non è stato invocato, e dimostra davvero la preservazione di `ThinkingLevel.HIGH`.

---

### NON BLOCCANTI

#### N2-1 — `AssistantEngine.copyConversation` rimuove i built-in da `lastToolNames`, rompendo l'ordine del prefisso degli schemi tra turni
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:1068`
- **Dettaglio:** `lastToolNames = source.lastToolNames.filter { registry.find(it) != null }` elimina `ToolRegistry.BUILT_IN` (`apri_categoria`, `apri_sottocategoria`, `cerca_strumenti`, `altri_tool`, `modello_avanzato`), perché `registry.find(name)` restituisce `null` per i built-in (`Tools.kt:247`). Quando in un turno il modello apre una categoria o cerca uno strumento, `AiOrchestrator.grown` accoda i nuovi schemi **dopo** i built-in (es. `[apri_categoria, cerca_strumenti, meteo_adesso]`); al turno successivo `copyConversation` elimina i built-in da `lastToolNames` (`[meteo_adesso]`) e `AiOrchestrator.continued` sposta i built-in in fondo (`[meteo_adesso, apri_categoria, cerca_strumenti]`), invalidando la cache del prefisso del provider.
- **Correzione (1 riga, consigliata nello stesso giro di B2-1):**
  ```kotlin
  lastToolNames = source.lastToolNames.filter { it in ToolRegistry.BUILT_IN || registry.find(it) != null }
  ```

#### N2-2 — Gap pre-esistente in `preflightAssistantRequest` / `replayContext` su turno `locked == true`
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantRuntime.kt:566-575`; `ConversationsRepository.kt:653-664`; `AssistantEngine.kt:306`
- **Dettaglio:** prima di arrivare a `rebuild(..., locked = true)`, in produzione `AssistantEngine` chiama `preflight(request)` -> `preflightAssistantRequest` -> `conversations.replayContext` -> `branch(..., locked = false)`. Su una chat sbloccata il cui ultimo scambio ha un'immagine, questo rilegge il file da disco; con `modelPolicy.helper != null` chiama l'helper visivo sull'immagine sbloccata; con modello solo-testo senza helper blocca la domanda da lockscreen (in `TurnPromptEngineTest` non emerge perché `HistoryHarness` mocka `runtime.preflight`).
- **Correzione:** propagare `locked` (includendo `screen.current?.lockscreen == true`) fino a `preflightAssistantRequest` / `replayContext`, o saltare gli allegati della storia in `preflightAssistantRequest` quando il turno è `locked`.

#### N2-3 — Rifiniture di efficacia sulle prove di regressione
- **File:** `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/runtime/LongHistoryEngineTest.kt:382-460`
- **Dettaglio:**
  1. In `fencedErrorNeverPollutesCachedBranch` (`:408-421`), il turno 2a lancia in `streamHandler` prima che `AiOrchestrator` aggiunga lo scambio (`conversation.exchanges += ...`), mentre il turno 2b (`TurnPrivacyInvalidated` post-stream) parte con `memMap[cid] == null` già svuotata dal 2a (`rebuild` invece di cache-hit). Per coprire in un colpo solo lo scenario esatto di B-01/B1, invertire 2b prima di 2a (o aggiungere un turno pubblico prima di 2b) e/o iniettare un errore nella transazione `withTurnPrivacy` dopo `askWithRequestPreview`.
  2. In `duplicateAttachmentsAndMissingLastFile` (`:441-459`), `photo()` produce `ContentPart.Image`, il cui `displayName` è `"immagine"` (`Model.kt:30`), non `"foto.png"`: l'asserzione `!contains("foto.png")` a `:459` passerebbe anche senza la correzione NB-03 a `ConversationsRepository.kt:707`. Usare un `PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "segreto.pdf", ...)` oppure verificare anche `!contains("(immagine)")`.
  3. Manca una prova dedicata per **N2** (`modelPolicy.helper != null` con `ContentPart.Image` dentro `exchange.messages`).

#### N2-4 — Nota residua Giro 1 NB-06 (UX «Automatico» con `ThinkingChoice.STYLE`)
- Resta accodata come da Giro 1 (non richiesta tra le chiusure obbligatorie di Giro 2): con `STYLE`, la UI mostra «Automatico» acceso e `ChatViewModel.setThinking` non condivide `styleLock` con `AssistantSettingsViewModel`.

---

## 4. Verdetto finale

**`NON SI UNISCE`**

*(Gradle NV · dispositivo NV — verdetto basato su audit statico integrale del diff `0d7efb9..9083da8`, dei file completi toccati e di `engine/` R35 `5616b73c`. Correggere il bloccante **B2-1** in `ThinkingChoiceWiringTest.kt` — preferibilmente insieme alla riga di **N2-1** in `AssistantEngine.kt:1068` e alle rifiniture **N2-2 / N2-3** — e rieseguire `--rerun`.)*
