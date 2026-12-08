# F12.pampai.2a · Verifica giro 1 — Critico indipendente #2 (Gemini 4 Neon xhigh)

- **Sottofase:** F12.pampai.2a («L'IA che lavora meglio: contesto in coda, conversazione intera, prompt nuovo, ricerca strumenti, PA-12 e contatore»)
- **Worktree:** `D:\t3-worktrees\pampai\f12-2a` (audit in sola lettura su codice e test; nessuna modifica a file di produzione o di test)
- **Ramo:** `f12/2a-contesto-storia-prompt`
- **Intervallo esaminato:** `46b981f74625ea73d5f2f5155b5fc16f3cc7b9c1..0d7efb902d935dee9b55357eebdaad2ce3358f23` (`main..HEAD`, 32 file, +5.811 / −237 righe), oltre a `docs/piano-4.0/F2a-brief.md`, `docs/piano-4.0/F2a-report.md`, `docs/piano-4.0/piano.md` e ai moduli rilevanti di `engine/` R35 (`5616b73c29e1872aaee6a30436ce9ab4d1bf52db`).
- **Stato esecuzioni:** **Gradle NV · dispositivo NV** (nessuna build, nessun test e nessun emulatore lanciato in questa verifica; i 1.286/1.286 esiti `--rerun` su `0d7efb9` sono quelli dichiarati in `F2a-report.md`). `local.properties` e segreti mai letti né stampati.
- **Esito:** **NON SI UNISCE** (**3 Bloccanti**, **6 Non bloccanti**)

---

## 1. Sintesi dell'audit

L'impianto generale di `F12.pampai.2a` è pulito, ben strutturato e copre quasi integralmente i requisiti di `F2a-brief.md` e `piano.md`:
- I controlli meccanici (gitlink `engine/`, file protetti, `git diff --check`, schema Room v14 `14.json` e `7..13.json`, nomi `@Test < 50` caratteri) sono tutti puliti.
- Il prompt di sistema è sotto i 1.300 gettoni (~1.106 testo / ~1.113 voce con 7 app collegate), stabile byte per byte tra turni, privo di `modello_avanzato`, di contraddizioni e di maiuscole urlate, con `cerca_strumenti`, `apri_categoria`, conti, risultati tagliati, fonti, tre esempi e righe delle app raggiungibili.
- Lo schema Room v14 (`exchange_records`, `branch_summaries`, `conversations.loadedToolsJson`), la codifica `ExchangeCodec` senza byte/base64 e senza `ToolResult` orfani, il mancato caricamento da disco degli allegati vecchi (PDF da 10 MB = 0 byte letti), la ricerca differita con `skipRouter` + `PreRouter.named` e il contatore P-09 (`previewRequest` / `askWithRequestPreview` / `lastCallUsage`) sono sostanzialmente coerenti.

Tuttavia emergono **3 difetti Bloccanti** che impediscono l'unione prima di una correzione mirata:
1. **B1 (Privacy & integrità cronologia in RAM):** i turni protetti da privacy fence (`requiresPrivacyFence`, quindi anche i turni privati, oppure `sourcedMemoryFenced`) mutano in-place l'istanza `Conversation` viva in `memoryConversations`, ma sui rami di errore/cancellazione (`CancellationException`, `ProviderAdmissionDenied`, `ProviderObserverFailure`, `AssistantFailure`, `Throwable`) **non** invocano `dropUncommitted` né rimuovono la voce da `memoryConversations`; un successivo `Edit`/`Regenerate` (stesso `historyLeafId`) riusa quella `Conversation` contaminata con lo scambio non commesso o privato.
2. **B2 (Privacy da telefono bloccato & corruzione stato sbloccato):** su un turno `locked == true` agganciato a una conversazione sbloccata esistente (scenario reale se lo schermo si blocca a overlay aperto, e testato direttamente su `AssistantEngine`): (a) `attachments` dell'ultimo scambio sbloccato non viene azzerato, quindi `HistoryCompactor.replayOf` rimanda al modello la foto/PDF privata sbloccata; (b) `conversationTitle` (`autoTitled`) entra in `turnContext` da bloccato potendo nominare app collegate e dati personali; (c) il commit sovrascrive `loadedGroupsJson`/`loadedToolsJson` su Room e sostituisce `memoryConversations[cid]` con la storia svuotata da bloccato.
3. **B3 (Sicurezza `RouterServedModels` / `keepTurnModel`):** `RouterServedModels` indicizza i modelli serviti solo su `(provider, model)` senza includere il router richiesto (`requested`), e `RuntimeBudgetCoordinator.helper` eredita il `RouterServedModels` del padre anziché isolarne uno proprio; un modello servito da un router (es. `openrouter/auto` in `helper`) risulta autorizzato sotto un router diverso (`openrouter/free`) nella domanda principale (e viceversa).

Seguono inoltre **6 rilievi Non bloccanti** (edge case di `PromptBuilder.stripMemory`, `modelPolicy.helper` con `longHistory`, tre rifiniture di wiring PA-12, `ContextMeter.fromPreview` su failover allo stadio 1, micro-ottimizzazioni di `ExchangeCodec`/`saveBranchSummary`/app disinstallata a caldo, e lacune di copertura dei test).

---

## 2. Verifica puntuale per area

### 2.1 Controlli meccanici

| Controllo | Esito | Evidenza |
|---|---|---|
| `HEAD` e base `main` | OK | `HEAD = 0d7efb902d935dee9b55357eebdaad2ce3358f23`, `main = 46b981f74625ea73d5f2f5155b5fc16f3cc7b9c1`, working tree pulito |
| `git diff --check main..HEAD` | OK | Exit 0, zero anomalie whitespace/conflitti |
| Gitlink `engine/` e stato submodule | OK | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, `git -C engine status --short` vuoto |
| `engine.properties`, `docs/piano-4.0/piano.md`, `7.json..13.json` | OK | `git diff main..HEAD` vuoto su tutti i file protetti; solo `14.json` aggiunto (SHA-256 `f166dc2a7fcd66c7d960511a59ac8dba6f4401167a93a31f80b2f190b3a1b450`) |
| Nomi di tutti i nuovi `@Test < 50` caratteri | OK | Verificati tutti i 32 file nel diff: massimo **48** caratteri inclusi i backtick (`46` interni) in `PromptBuilderTest` (`` `ricerca strumenti, conti, tagli, fonti, esempi` ``); tutti gli altri nuovi `@Test` ≤ 40 caratteri |

### 2.2 Prompt di sistema, `turnContext`, `stripMemory` e lockscreen

| Controllo | File e righe | Esito |
|---|---|---|
| Prompt `< 1.300` gettoni, fermo byte per byte, senza `modello_avanzato`, contraddizioni o maiuscole urlate | `PromptBuilder.kt:80-121` | OK |
| `cerca_strumenti`, `apri_categoria`/`apri_sottocategoria`, conti, risultati tagliati, fonti, 3 esempi, una riga per app | `PromptBuilder.kt:89-120` | OK |
| Separazione `buildSystem` vs `buildTurnContext` (nessun dato dinamico nel sistema; campi su una riga sola con `oneLine`) | `PromptBuilder.kt:80-143, 184` | OK |
| `stripMemoryFromTurnContext` / `stripMemory` (edge case `Message.User` secondari da allegati tool, `memoryBlock` multilinea, intestazione EN) | `PromptBuilder.kt:152-182` | **N1** |
| Privacy da telefono bloccato (allegato sbloccato in `last.attachments`, `conversationTitle` in `turnContext`, sovrascrittura `loadedGroups`/`loadedTools`/`memoryConversations`) | `AssistantEngine.kt:425-431, 532, 643-646, 678-685` | **B2** |

### 2.3 Room v14, `LongHistory.kt`, `ExchangeCodec`, `ConversationsRepository.kt`, `AssistantEngine.kt`

| Controllo | File e righe | Esito |
|---|---|---|
| Schema v14 (`14.json`, `AutoMigration(13→14)`, indici `conversationId`, FK `ON DELETE CASCADE`, `loadedToolsJson DEFAULT NULL`) | `PampaiDatabase.kt:61, 244-245, 458, 481-503`; `LongHistory.kt:40-74`; `14.json` | OK |
| Pulizia esplicita in `discardVersion`, `delete`, `deleteAll` (e quindi `deleteTemporary`) | `ConversationsRepository.kt:480-481, 840-841, 872-873` | OK |
| `ExchangeCodec`: zero base64/byte binari, `attachmentRef` con `IdentityHashMap` + `used` (anche allegati identici / file mancanti), taglio `≤ 131_072` B senza mai creare `ToolResult` orfani o `toolCalls` spaiati, `thoughtSignature` preservata | `LongHistory.kt:138-260`; `ConversationsRepository.kt:759-802` | OK (**N5** per `raw` ≤ 4096 e fence) |
| PDF da 10 MB su turni vecchi (0 byte da disco) vs ultimo turno (riletto su `Dispatchers.IO`) | `ConversationsRepository.kt:684-711` | OK |
| `branch_summaries` e `HistoryCompactor.covered`: isolamento fra rami, allineamento `lastAtMillis`/`lastQuestion`/`exchanges`, esclusione turni privati | `ConversationsRepository.kt:714-752, 777-791`; `AssistantEngine.kt:647-652` | OK (**N5** per upsert ridondanti) |
| Igiene ricordi prima/dopo riassunto (D4 = B, C3, PA-09) | `AssistantEngine.kt:499-524, 623, 647-652, 1055-1062` | OK |
| `memoryConversations`: reflection `OrdinaryTurnPrivacyTest` OK; mutazione in-place su turni `fenced` e mancato `dropUncommitted` / eviction su errore o cancellazione | `AssistantEngine.kt:433, 748-789` | **B1** |
| `modelPolicy.helper != null` su storia lunga (`Exchange.messages` non convertiti da `interpretImages`) | `AssistantEngine.kt:436-441` | **N2** |

### 2.4 Ricerca strumenti, `deferred`, `PreRouter.named`, `skipRouter`, `loadedTools`

| Controllo | File e righe | Esito |
|---|---|---|
| App remote in `deferred` (fuori da `ariaRouter` e `categories`, dentro `deferredCategories` e `cerca_strumenti`) | `RegistryBuilder.kt:92-99, 204-212`; `PampaiCatalog.kt:13` | OK |
| `searchTerms` su app remote + gruppi di casa (`email`/`mail`/`posta` in `CONTATTI`, `GROUP_WORDS` per `giornaliero`/`orario`) | `RegistryBuilder.kt:227-239, 287-337` | OK |
| `LockscreenPolicy.restrict` (`deferred = emptySet()`, `searchTerms` filtrati ai gruppi ammessi) | `LockscreenPolicy.kt:53-69` | OK |
| Plugin su app differita (motore + `ChatViewModel.plugins`) | `AssistantEngine.kt:489, 1047-1048, 1152`; `ChatViewModel.kt:253` | OK |
| `PreRouter.named`, `!actionsEnabled`, `lockscreen`, `skipRouter` e verdetto sicuro vs incerto con `AiOrchestrator.localInitialGroups`/`preload` | `PreRouter.kt:31, 58-79`; `RegistryBuilder.kt:246-280`; `AssistantEngine.kt:542-565, 1030-1044` | OK |
| `loadedTools` salvati e ricaricati (app disinstallata tra riavvii filtrata in `rebuild`; a caldo filtrabile anche in `PromptContext`) | `AssistantEngine.kt:646, 1015` | OK (**N5** per disinstallazione a caldo) |

### 2.5 PA-12 (`ThinkingPolicy`, `PampaiSettingsStore`, `AssistantSettingsViewModel`, `ChatViewModel`)

| Controllo | File e righe | Esito |
|---|---|---|
| Precedenza `conversazione > esplicito > stile > euristica`, fix `modelPolicy != null` con `effort == null`, upgrade pre-2a | `ThinkingPolicy.kt:21-44`; `PampaiSettingsStore.kt:27, 56, 92-107, 138`; `AssistantEngine.kt:549-556` | OK |
| Wiring `applyModelStyle` / `saveModelStyle` / `setThinking` / `setThinkingAuto` / `saveAndVerify` | `AssistantSettingsViewModel.kt:132-179, 196-201, 229`; `ChatViewModel.kt:314-320` | **N3** |

### 2.6 Sicurezza `keepTurnModel` + `RouterServedModels`

| Controllo | File e righe | Esito |
|---|---|---|
| Modelli concreti blindati (`!ModelRouting.isRouter`), `FreeOnlyGuard` invariato, tetti `RuntimeBudgetCoordinator` invariati, thread-safety (`ConcurrentHashMap.newKeySet`), nessun leak tra turni/conversazioni top-level, `job()` isolato | `DispatchAudit.kt:20-65`; `RuntimeBudgetCoordinator.kt:111, 297-315` | OK |
| Binding `servedModel` al router `requested` e isolamento di `budgets.helper(...)` dal `RouterServedModels` del padre | `DispatchAudit.kt:26-37`; `RuntimeBudgetCoordinator.kt:283-292` | **B3** |

### 2.7 `ContextMeter` + P-09

| Controllo | File e righe | Esito |
|---|---|---|
| Coerenza bozza (`previewRequest`), primo invio (`askWithRequestPreview`), completamento (`lastCallUsage`/`lastCallModel`/`lastCallContextWindow`) | `ContextMeter.kt:95-115`; `AssistantEngine.kt:613-664, 1135-1212` | OK (**N4**) |
| `estimateContext` su `Dispatchers.IO` (non blocca Main su PDF fallback) e non muta `memoryConversations` (`copyForRequestPreview`) | `AssistantEngine.kt:1145-1150, 1210` | OK |
| Finestra `null` prima della risposta su `openrouter/free` e `openrouter/auto` | `ContextMeter.kt:95-96, 107, 114, 226-229` | OK |

---

## 3. Rilievi

### Bloccanti

#### B1 — Turni `fenced` (`requiresPrivacyFence` / `sourcedMemoryFenced`) mutano in-place `memoryConversations` e saltano `dropUncommitted` ed eviction su errore o cancellazione (leak di scambi privati/non commessi su `Edit`/`Regenerate`)
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:433-434, 748-789`
- **Dettaglio:**
  1. A riga 433, quando `existingCache.leafId == started.historyLeafId`, `conversation` è il riferimento diretto all'istanza mutabile `Conversation` custodita in `memoryConversations[conversationId]` (anche per un turno con `turnPrivacy.requiresPrivacyFence == true` o `sourcedMemoryFenced == true`).
  2. Durante `orchestrator.askWithRequestPreview(...)`, `AiOrchestrator` muta quell'istanza in-place (appende il nuovo `Exchange` in `conversation.exchanges`, aggiorna `summary`, `loadedGroups`, `loadedTools`, `lastToolNames`).
  3. Nei blocchi `catch` per `ProviderAdmissionDenied` / `ProviderObserverFailure` (:752), `CancellationException` (:765), `AssistantFailure` (:779) e `Throwable` (:786), `dropUncommitted(c, turnBase)` è incatenato **dopo** `takeUnless { fenced }` (o dentro `if (!fencedCancel)`), e quando `fenced == true` **non** viene rimossa la voce da `memoryConversations`:
     ```kotlin
     // :765
     if (!fencedCancel) keepCached(started, used?.also { c -> dropUncommitted(c, turnBase) })
     // :786
     used.takeUnless { fencedErr }?.also { c -> dropUncommitted(c, turnBase) }
     ```
  4. Anche su un turno **non** fenced annullato su `Anchor.Edit`/`Anchor.Regenerate` con versione vuota scartata (`closeCancelledTurn` torna `false`, :763-766), `dropUncommitted` non viene chiamato pur potendo aver mutato `used`.
- **Scenario concreto:**
  1. Turno 1 pubblico su `cid` committato (`memoryConversations[cid]` ha `leafId = ans1`, `exchanges = [E1]`).
  2. Turno 2 (`Anchor.Continue`, `historyLeafId = ans1`) esegue una lettura privata su ClasseViva/Fluidify o profilo (`requiresPrivacyFence = true`, `turnPrivacy.privateTurn = true`). `AssistantEngine` riusa in-place l'oggetto `Conversation` di `memoryConversations[cid]`. `askWithRequestPreview` termina e appende `E2_PRIVATO` a `conversation.exchanges`.
  3. Prima del commit (es. cancellazione dell'utente durante `saver.cancelAndJoin()` o errore SQLite/IO in `turnPrivacy.commit`), l'esecuzione entra in `catch (CancellationException)` (:757, `fencedCancel = true`) o `catch (Throwable)` (:783, `fencedErr = true`). Né `dropUncommitted` né `memoryConversations.remove(cid)` vengono eseguiti.
  4. `memoryConversations[cid]` resta vivo con `leafId = ans1` e `exchanges = [E1, E2_PRIVATO]`.
  5. L'utente tocca «Modifica e rinvia» o «Rigenera» sul Turno 2 (`started.historyLeafId == ans1 == existingCache.leafId`): il turno successivo — anche del tutto pubblico — riusa quell'istanza e invia al provider (ed eventualmente riassume in `branch_summaries`) lo scambio privato mai commesso `E2_PRIVATO`.
- **Correzione proposta:**
  1. Se `turnPrivacy.requiresPrivacyFence` (o `sourcedMemoryFenced`) è vero, non mutare in-place `existingCache.conversation` (ricostruire con `rebuild` o clonare i contenitori della `Conversation` prima di passarla all'orchestratore).
  2. In **tutti** i rami `catch` (`TurnPrivacyInvalidated`, `ProviderAdmissionDenied`/`ProviderObserverFailure`, `CancellationException`, `AssistantFailure`, `Throwable`), eseguire **sempre** incondizionatamente `used?.let { dropUncommitted(it, turnBase) }` prima di qualsiasi filtro su `fenced` o `closeCancelledTurn`, e quando `fenced` è vero (o su scarto di versione che aveva riusato la cache) chiamare sempre `savedConversationId?.let { memoryConversations.remove(it) }`.
  3. Aggiungere una prova dedicata in `LongHistoryEngineTest`.

#### B2 — Privacy da telefono bloccato e corruzione dello stato sbloccato su conversazione esistente (allegato sbloccato e titolo con app collegata inviati al modello; `loadedGroups`/`loadedTools`/`memoryConversations` sovrascritti)
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:425-431, 532, 643-646, 678-685`
- **Dettaglio:**
  Quando un turno gira con `locked == true` su una conversazione `cid` che contiene già turni sbloccati (possibile in produzione se il telefono si blocca mentre l'overlay è visibile con `screen.current?.lockscreen == true`, ed è il percorso esplicitamente coperto dal ramo `if (locked)` di `AssistantEngine.kt:425` e da `TurnPromptEngineTest.lockscreenTurnNamesNoConnectedApp`):
  1. **Leak di allegato sbloccato (:428-431):** `rebuild(...)` chiama `conversations.branch(...)` che carica in `history.exchanges.last().attachments` i file binari dell'ultimo scambio sbloccato (`ConversationsRepository.kt:691-694, 705`). La riga 429 azzera `messages = emptyList(), fence = null` ma **lascia intatto `attachments`**. Poiché `messages` è vuoto, `HistoryCompactor.replayOf` (`Conversation.kt:287-288`) ripiega su `exchange.attachments` per l'ultimo scambio e invia al modello la foto o il PDF privato del turno sbloccato!
  2. **Leak del titolo auto-generato in `turnContext` (:532):** `conversationTitle = stored?.title?.takeIf { stored.autoTitled }` non controlla `locked`. Se il titolo auto-generato della chat sbloccata nomina un'app collegata o un dato personale (es. `"Voti di matematica su ClasseViva"`), viene scritto in `turnContext` (`Conversazione: Voti di matematica su ClasseViva`), violando il vincolo del brief § 1.1 (*«da bloccato NESSUN nome di app collegata entra mai né nel prompt di sistema né in `turnContext`»*).
  3. **Sovrascrittura distruttiva dello stato sbloccato (:643-646, :678-685):** al commit del turno bloccato, `conversations.setLoadedGroups` e `conversations.setLoadedTools` sovrascrivono su Room i gruppi/strumenti della conversazione con il sottoinsieme ridotto del lockscreen (cancellando i tool delle app collegate e i gruppi sbloccati salvati), e `memoryConversations[cid]` viene sovrascritto con la `conversation` svuotata (`messages = emptyList()`, `summary = null`), così il successivo turno sbloccato perde la storia lunga e il riassunto in RAM.
- **Scenario concreto:**
  1. Da sbloccato l'utente allega uno screenshot bancario (`estratto.png`) o chiede dei voti su ClasseViva; la chat riceve `autoTitled = true, title = "Voti su ClasseViva"` e `loadedTools = ["cv_voti_media"]`.
  2. A schermo bloccato (`Surface.SESSION`, `locked = true`) parte una domanda sulla stessa `cid`: il modello riceve sia i byte di `estratto.png` (riproposti da `HistoryCompactor.replayOf`) sia `Conversazione: Voti su ClasseViva` in `turnContext`; al termine della risposta, `loadedToolsJson` in Room diventa `[]` e `memoryConversations[cid]` perde tutti gli `Exchange.messages` e il riassunto.
- **Correzione proposta:**
  1. A riga 429 azzerare anche gli allegati (e, in `rebuild`, evitare persino di rileggere i file da disco quando `locked == true`):
     ```kotlin
     history.exchanges[index] = history.exchanges[index].copy(attachments = emptyList(), messages = emptyList(), fence = null)
     ```
  2. A riga 532: `conversationTitle = if (locked) null else stored?.title?.takeIf { stored.autoTitled }`.
  3. A righe 643-652: quando `locked == true`, non sovrascrivere `loadedGroupsJson`, `loadedToolsJson` né `branch_summaries` della conversazione sbloccata.
  4. A righe 675-686: `if (turnPrivacy.privateTurn || locked) { memoryConversations.remove(conversationId) }` così il successivo turno sbloccato ricostruisce sempre la storia lunga completa da Room.
  5. Estendere `TurnPromptEngineTest.lockscreenTurnNamesNoConnectedApp` con un allegato e un titolo `autoTitled` contenente il nome dell'app collegata, verificando che nessuno dei due entri nella richiesta e che `loadedTools` su Room resti intatto.

#### B3 — Sicurezza `RouterServedModels`: manca il legame col router richiesto (`requested`) e `RuntimeBudgetCoordinator.helper` eredita il `RouterServedModels` del turno padre
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/DispatchAudit.kt:20-38`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/RuntimeBudgetCoordinator.kt:283-292`
- **Dettaglio:**
  1. In `RouterServedModels.note(provider, requested, model)` (:26-30), la chiave salvata è `"${provider.name}|$model"`, perdendo `requested` (cioè **quale** router ha servito `model`). Di conseguenza `allows(identity, provider, model)` (:33-35) autorizza `model` per **qualsiasi** router su quel provider (`openrouter/free` e `openrouter/auto` sono intercambiabili dentro lo stesso `RouterServedModels`).
  2. In `RuntimeBudgetCoordinator.helper(identity, block)` (:291), `withContext(context(...))` **non** sostituisce l'elemento `RouterServedModels` del contesto coroutine, ereditando quello del `foreground(...)` padre.
- **Scenario concreto:**
  Con «Solo modelli gratuiti» spento e `ModelPolicy(identity = ExactModel(OPENROUTER, "openrouter/free"), helper = ExactModel(OPENROUTER, "openrouter/auto"))`:
  1. `ModelSelection.interpretImages` esegue dentro `budgets.helper(ExactModel(OPENROUTER, "openrouter/auto"))`. Il router `openrouter/auto` risponde servendo un modello a pagamento (es. `anthropic/claude-sonnet-4`). `audited` registra `"OPENROUTER|anthropic/claude-sonnet-4"` nel `RouterServedModels` condiviso col padre.
  2. Nel giro principale (vincolato a `openrouter/free`), `served.allows(ExactModel(OPENROUTER, "openrouter/free"), OPENROUTER, "anthropic/claude-sonnet-4")` restituisce **`true`** sia in `audited` sia in `RuntimeBudgetCoordinator.Adapter.beforeAttempt`, pur non essendo mai stato servito da `openrouter/free`.
  3. Analogo leak inverso: un modello servito da `openrouter/free` nel giro 1 risulta autorizzato dentro una successiva chiamata `budgets.helper(ExactModel(OPENROUTER, "openrouter/auto"))` per un'immagine restituita da un tool.
  *(Nota: con «Solo modelli gratuiti» acceso, `FreeOnlyGuard` blocca comunque qualsiasi modello a pagamento; e i modelli concreti non-router restano sempre blindati.)*
- **Correzione proposta:**
  1. In `RouterServedModels` (`DispatchAudit.kt:29, 35, 37`), includere `requested` nella chiave:
     ```kotlin
     private fun key(provider: ProviderId, router: String, model: String) = "${provider.name}|$router|$model"
     ```
     registrando `key(provider, requested, model)` in `note` e verificando `key(provider, identity.model, model) in served` in `allows`.
  2. In `RuntimeBudgetCoordinator.helper` (`:291`), installare un'istanza isolata `+ RouterServedModels()` nel `withContext`.
  3. Aggiungere un test in `RouterKeepTurnModelTest` che verifichi che un modello servito da `openrouter/auto` non è ammesso per `openrouter/free` e che `helper()` non contamina `foreground()`.

---

### Non bloccanti

#### N1 — `PromptBuilder.stripMemory` / `stripMemoryFromTurnContext`: edge case su `Message.User` secondari, `memoryBlock` multilinea e intestazione inglese
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/prompt/PromptBuilder.kt:152-182`
- **Dettaglio:**
  1. `stripMemory(messages)` (:164-168) applica `stripMemoryFromTurnContext` a **ogni** `Message.User` e a **ogni** `ContentPart.Text` dello scambio — compresi i `Message.User` secondari aggiunti da `AiOrchestrator` (`AiOrchestrator.kt:907, 935`) per gli allegati estratti dai tool, che **non** contengono `contextHeader`. Quando `contextHeader` è assente, `lastIndexOf(head)` vale `-1` e `from` ripiega su `0` (:155): se il testo di un documento restituito da un tool (o una domanda con `turnContext` vuoto) contiene la riga `MEMORY_HEADER`, viene troncato silenziosamente fino in fondo.
  2. `memoryBody(block)` (:175-182) non impedisce che una riga del blocco memoria (es. una vecchia riga multilinea di Room `memories.text` letta via `fallbackPrompt` a cassaforte illeggibile) sia uguale a `contextHeader`: in tal caso `text.lastIndexOf(head)` salterebbe **dopo** `MEMORY_HEADER` e `stripMemoryFromTurnContext` non toglierebbe più i ricordi!
  3. `contextHeader` (:171-173) è calcolato solo per `"it"`; se una chiamata usasse `AiPrompts.turnContext("en", ...)`, una domanda utente che cita `MEMORY_HEADER` prima del contesto verrebbe tagliata.
- **Correzione proposta:**
  - In `stripMemory(messages)`, operare solo sul primo messaggio (`index == 0`, `parts[0]`) richiedendo la presenza dell'intestazione `AiPrompts.turnContext` (`it` o `en`) per tagliare un messaggio già incapsulato, lasciando `stripMemoryFromTurnContext` per il contesto nudo o incapsulato con supporto a entrambe le intestazioni `it`/`en`.
  - In `memoryBody(block)`, filtrare/appiattire eventuali righe che coincidono con `contextHeader` (o prefissare le righe di continuazione) così nessuna riga di memoria può mai mascherare `MEMORY_HEADER`.

#### N2 — `modelPolicy.helper != null` con `longHistory = true`: `interpretImages` converte `exchange.attachments` ma non `exchange.messages`
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:436-441`
- **Dettaglio:** Quando l'utente cambia modello a metà chat passando da un modello nativo con visione (che ha salvato `attachmentRef` in `exchange_records` al turno 1) a un modello solo testo con supporto visivo (`modelPolicy.helper != null`), le righe 438-440 traducono in testo solo `exchange.attachments`, lasciando intatte le `ContentPart.Image` dentro `exchange.messages`. Con `longHistory = true`, `HistoryCompactor.replayOf` (`Conversation.kt:294`) usa `exchange.messages` (ignorando `exchange.attachments`), quindi `AiOrchestrator.fit` scarta la foto come non leggibile pur avendo appena invocato l'helper. Inoltre la mutazione `conversation.exchanges.clear()/addAll(...)` modifica in-place l'istanza in `memoryConversations`.
- **Correzione proposta:** Applicare `interpretImages` anche alle parti di `Message.User` nell'ultimo scambio di `exchange.messages` (solo su una copia non condivisa con la cache), oppure quando `helper != null` e `last.messages` contiene `ContentPart.Image` convertirne le parti `Message.User`.

#### N3 — Rifiniture di wiring PA-12 in `AssistantSettingsViewModel` (`saveAndVerify`, `setThinkingAuto`, `saveModelStyle`)
- **File:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsViewModel.kt:132-146, 171-179, 229`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/ThinkingPolicy.kt:32`
- **Dettaglio:**
  1. **`saveAndVerify` (:142):** quando l'utente ha uno stile scelto (es. `FAST`), imposta poi un livello esplicito (`HIGH`, `ThinkingChoice.EXPLICIT`) e in seguito aggiunge una seconda chiave provider, `settingsStore.applyModelStyle(...)` chiama internamente `setThinking(AiModelStyles.thinking(choice.style))` (`LOW`) sovrascrivendo il livello esplicito salvato in `AiSettings.thinking` mentre `thinkingChoice` resta `EXPLICIT`.
  2. **`setThinkingAuto` (:229):** non è serializzato con `styleLock`, a differenza di `applyModelStyle` (:158) e `setThinking` (:197); un tocco ravvicinato stile → «Automatico» mentre `applyModelStyle` carica i cataloghi può far sovrascrivere `ThinkingChoice.AUTO` con `ThinkingChoice.STYLE`.
  3. **`saveModelStyle` da scelta manuale «Su misura» (:171-179, chiamato da `FluidAiModelStyle.kt:150`):** se un utente non aveva mai scelto uno stile (`style.chosen == false`, `thinkingChoice == null`, euristica attiva) e sceglie a mano un singolo modello, `chosenByHand()` imposta `chosenAtMillis != null` (`style.chosen = true`, stile di default `BALANCED`) lasciando `thinkingChoice = null`: `ThinkingPolicy.resolve` passa silenziosamente dall'euristica al livello fisso dello stile `BALANCED` (`MEDIUM`).
- **Correzione proposta:**
  1. In `saveAndVerify`, se l'utente ha un livello esplicito attivo, preservare `current.thinking` dopo `settingsStore.applyModelStyle`.
  2. Serializzare `setThinkingAuto` dentro `styleLock.withLock`.
  3. In `saveModelStyle`, se `pampaiStore.current().thinkingChoice == null && pampaiStore.current().thinkingAuto && !settingsStore.current().modelStyle.chosen`, scrivere esplicitamente `ThinkingChoice.AUTO` così scegliere un modello a mano non attiva implicitamente il ragionamento dello stile `BALANCED`.

#### N4 — `ContextMeter.fromPreview` su failover allo stadio 1, `preferReader` in `estimateContext` e `ContextMeter.toolSpecs`
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:615, 1139`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/ContextMeter.kt:95-96, 156-188`
- **Dettaglio:**
  1. A riga 615 di `AssistantEngine`, `ContextMeter.fromPreview(preview, first)` cerca `preview.modelId` nel catalogo di `first`, ignorando `preview.contextWindow`: se lo stadio 1 del router ha fatto failover da `first` (es. Groq) a `ordered[1]` (es. Gemini), `window(first, preview.modelId)` torna `null` anche se `preview.contextWindow` conteneva la finestra del provider reale (`1_048_576`).
  2. In `estimateContext` (:1139), con `policy == null` e allegati in attesa, non si applica `preferReader(..., attachments)` (usato invece da `chosenProviders` a :961): se il primo servizio non legge immagini e il secondo sì, la bozza stima contro il primo anziché il secondo.
  3. `ContextMeter.toolSpecs` (:156-188, usato da `ContextRingTest`) non riflette ancora `loadedTools` e `searchTool` del catalogo differito.
- **Correzione proposta:** Usare `preview.contextWindow?.takeIf { it > 0 && !isRouter(ready.provider.id, preview.modelId) && !preview.modelId.startsWith("openrouter/") }` in `ContextMeter.fromPreview` (con ripiego su `window(ready, preview.modelId)`), applicare `preferReader` a `:1139`, e allineare `ContextMeter.toolSpecs` a `AiOrchestrator.specsFor`.

#### N5 — Micro-rifiniture su `ExchangeCodec`, `saveBranchSummary` e `PromptContext` a caldo
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/LongHistory.kt:139-156`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:528, 538, 649-651`
- **Dettaglio:**
  1. In `ExchangeCodec.encode` (:139-156), se più messaggi `Assistant` hanno ciascuno un `raw ≤ 4_096` caratteri ma la somma supera `MAX_EXCHANGE_JSON_BYTES`, il ciclo accorcia i `ToolResult` e poi restituisce `null` senza mai provare a scartare i `raw` rimasti (che non servono fra riavvii). Inoltre, se uno scambio avesse `fence != null`, `ToolText.limit`/`take` potrebbe tagliare il tag di chiusura `</tool-fence>`.
  2. In `AssistantEngine.kt:649-651`, dopo che un riassunto è stato creato, ogni turno successivo riesegue `saveBranchSummary` (query intera su `messages` e `runs` + upsert) dentro la transazione di commit anche quando `conversation.summary` non è cambiato (`summary === summaryBefore`).
  3. A righe 528 e 538 di `AssistantEngine`, se un'app collegata viene disinstallata mentre la conversazione resta in `memoryConversations`, `turnContext` continua a elencare categorie/strumenti ormai assenti dal `registry` fino al riavvio (l'orchestratore li ignora senza errori, ma il testo in coda è impreciso).
- **Correzione proposta:** Scartare gli eventuali `raw` residui prima di accorciare i `ToolResult` (o prima di restituire `null`); chiamare `saveBranchSummary` solo se `conversation.summary != summaryBefore`; filtrare `loadedCategories` e `loadedTools` di `PromptContext` rispetto al `registry` corrente.

#### N6 — Piccole lacune di copertura nei test
- **File:** `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/runtime/LongHistoryEngineTest.kt`, `TurnPromptEngineTest.kt`, `RouterKeepTurnModelTest.kt`; `PromptBuilderTest.kt`; `ExchangeCodecTest.kt`
- **Dettaglio:** Mancano prove esplicite per:
  1. Turno bloccato su chat sbloccata con allegato e titolo `autoTitled` contenente il nome dell'app collegata (avrebbe intercettato **B2**).
  2. Cancellazione/errore di commit su turno `fenced` seguito da `Edit`/`Regenerate` (avrebbe intercettato **B1**).
  3. Isolamento `RouterServedModels` fra `openrouter/free` e `openrouter/auto` e tra `budgets.foreground` e `budgets.helper` (avrebbe intercettato **B3**).
  4. `PromptBuilder.stripMemory` su scambio con secondo `Message.User` (allegato tool), `memoryBlock` con riga `contextHeader`, e `AiPrompts.turnContext("en", ...)`.
  5. `loadedTools` ricaricati dopo riavvio quando l'app remota è stata **disinstallata** nel frattempo (nessun crash, strumento ignorato).
  6. `saveExchange`/`branch` con **due allegati identici** (stesso tipo, dimensione e nome) e con **file cancellato su disco** per l'ultimo scambio.
- **Correzione proposta:** Integrare questi casi nel giro di correzione di **B1–B3**.

---

## 4. Verdetto finale

**NON SI UNISCE**

*(Gradle NV · dispositivo NV — verdetto basato su audit statico integrale del diff `46b981f..0d7efb9`, del brief `F2a-brief.md`, del piano `piano.md` e di `engine/` R35 `5616b73c`. Correggere i 3 rilievi Bloccanti **B1**, **B2** e **B3** — preferibilmente insieme ai Non bloccanti **N1–N6** — e rieseguire `--rerun` prima del Giro 2.)*
