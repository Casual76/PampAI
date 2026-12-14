# Verifica indipendente 2 (Neon) · F12 Cronologia «solo comandi rapidi» e intento naturale fonti

> **Data:** 14/12/2026
> **Worktree:** `D:\t3-worktrees\pampai\f12-cronologia` (ramo `f12/cronologia-e-intento`)
> **Micro-delta Giro 2:** `179cc38e..895cea76` (1 commit: `895cea76`)
> **Delta intero:** `4a6c7c11..895cea76` (3 commit: `8a342858`, `179cc38e`, `895cea76`)
> **`HEAD` verificato:** `895cea7636d4867abc98c536a197508050d5cec5`
> **Gitlink `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`git ls-tree HEAD engine`)
> **Modalità:** sola lettura su codice e test · **Gradle NV · dispositivo NV**

---

## Verdetto: **DA CORREGGERE**

- **BLOCCANTI:** **0**
- **DA CORREGGERE:** **1**
  - `R-4` · `UtilityChatsEngineTest.kt:67-82` (`modelTorchTurnSkipsTitleThenPromotes`): regressione nei test introdotta dal controllo `ok` di `N-1` in `ConversationsRepository.phoneUtilityTurn`. Nel test `HistoryHarness` gira con `ai.actionsEnabled == false` (default di `AiSettings`) e senza alcuna fotocamera configurata in Robolectric (`ShadowCameraManager`), quindi `TorciaTool.run` (`SystemTools.kt:43-46`) restituisce `ToolOutcome.ERROR` (`ok = false` in `traces` e `log.tools`). Con `N-1` attivo, `phoneUtilityTurn` torna `false` e le asserzioni alle righe 78–81 (`isUtilityOnly`, cronologia vuota, `titleCalls() == 0`, `!autoTitled`) falliscono.
- **Rilievi Giro 1 (`R-1`, `R-2`, `R-3`) e note (`N-1`, `N-5`, `N-6`):** tutti **CHIUSI** nel codice di produzione.
- **NOTE Giro 2:** **1** (`N2-1`, nota minore non bloccante sulla sincronizzazione iniziale del test `inFlightUtilityChatProtectedFromCleanup`).

Il codice di produzione dell'intero delta `4a6c7c11..895cea76` è pulito e pronto al merge; resta solo da riallineare il test `modelTorchTurnSkipsTitleThenPromotes` (`R-4`, 3–5 righe) in modo che lo strumento effimero esegua davvero con `ok = true` in Robolectric.

---

## 1. Controlli meccanici

| Controllo | Esito | Evidenza |
|---|---|---|
| `HEAD` esatto e ramo | **OK** | `HEAD` = `895cea7636d4867abc98c536a197508050d5cec5`, ramo `f12/cronologia-e-intento`, working tree pulito prima del verbale. |
| `git diff --check 179cc38e..895cea76` | **OK** | Exit code `0`, output vuoto. |
| `git diff --check 4a6c7c11..895cea76` | **OK** | Exit code `0`, output vuoto. |
| Gitlink `engine/` fermo | **OK** | `160000 commit 2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45 engine`. |
| File protetti invariati (Room v15) | **OK** | `git diff --name-only 4a6c7c11..895cea76 -- core-assistant/schemas/ docs/piano-4.0/piano.md docs/piano-4.0/STATO.md app/src/main/AndroidManifest.xml engine.properties settings.gradle` vuoto; `PAMPAI_DB_VERSION = 15` (`PampaiDatabase.kt:521`). |
| `:core-assistant` senza import Compose / `engine-ui` | **OK** | 0 import di `androidx.compose`, `fluidengine.ui` o `engine-ui` (solo 3 commenti KDoc). |
| PA-03 (`strictToolExecution = true`) e PA-06 (`freeOnly`) | **OK** | `strictToolExecution = true` intatto nei 3 siti (`AssistExecutor.kt:391`, `AssistantEngine.kt:906, 1722`); nessuna modifica a `FreeOnly`/budget/ammissione. |
| 0 query `LIKE` | **OK** | Nessun `LIKE` nel SQL del delta (solo 2 occorrenze in commenti KDoc). |
| Tutti i nuovi `@Test` `< 50` caratteri | **OK** | Tutti i 34 nuovi `@Test` del delta `4a6c7c11..895cea76` sono ≤ 39 caratteri; i 4 nuovi del Giro 2: `inFlightUtilityChatProtectedFromCleanup` (39), `droppedFailedSiblingClearsUtilityIndex` (38), `failedSecondTurnPromotesAndIndexesAll` (37), `failedToolTraceDoesNotHideChat` (30). |

---

## 2. Verifica puntuale dei rilievi Giro 1 e note

### 2.1 `R-1` — Protezione chat utility in coda/in avvio (`CHIUSO`)

- **Verificato:**
  - `AssistantRuntime.protectedConversationIds()` (`AssistantRuntime.kt:317-324`) acquisisce `lock` e raccoglie `activeConversation.value`, `sessionConversation.value`, `pending?.request?.conversationId` e `liveOwnerFlow.value.conversationId.takeIf { stateFlow.value.isBusy }`. Tutti e cinque i campi sono mutati esclusivamente sotto `lock`.
  - Usato in `AssistantRuntime.init` (`AssistantRuntime.kt:241`) e in `AssistantEngine.dropAbandonedUtility` (`AssistantEngine.kt:2011`: `runCatching { runtime.protectedConversationIds() }.getOrDefault(emptySet()) + setOfNotNull(keep)`).
  - La protezione copre sia la fase in coda (`pending != null`) sia la finestra successiva a `takePendingRequest()` prima che `beginTurn` raggiunga `startTurn` (`liveOwnerFlow.value.conversationId` con `isBusy == true`).
  - Test `UtilityChatsEngineTest.inFlightUtilityChatProtectedFromCleanup` (`UtilityChatsEngineTest.kt:107-151`): verifica che dopo `submitIfCurrent` + `selectConversation(null)` la chat `inFlight` resta protetta mentre `abandoned` viene rimossa, e che dopo `runtime.cancel()` `inFlight` esce da `protectedConversationIds()`.

### 2.2 `R-2` — Allineamento `PampaiSearchIndex` su `fail`/`cancel` e retrocessione (`CHIUSO`)

- **Verificato:**
  - `ConversationsRepository.fail` (`:825-829`) e `ConversationsRepository.cancel` (`:831-835`) chiamano `index { indexMessage(messageId) }` dopo la scrittura DAO.
  - Verificato in `PampaiSearchIndex.reindexMessage` (`PampaiSearchIndex.kt:381-394`): quando `assistant2` passa a `FAILED`/`CANCELLED`, `isUtilityOnly(cid)` diventa `false`, i messaggi `DONE` precedenti risultano assenti da `indexed`, quindi scatta `reindexConversation(cid)` che indicizza turno 1 + domanda turno 2 (mentre `assistant2` non `DONE` resta fuori tramite `searchable()`).
  - `ConversationsRepository.discardVersion` (`:686-689`) e `dropEmptyFailedSiblings` (`:736-739`) controllano `conversationDao.isUtilityOnly(...)` dopo la transazione e, se vero, chiamano `index { removeConversation(...) }` al posto di `removeMessages(...)`.
  - Test `UtilityChatsTest.failedSecondTurnPromotesAndIndexesAll` (`:275-295`) e `droppedFailedSiblingClearsUtilityIndex` (`:298-315`): coprono entrambi i percorsi (sia `fail` sia `cancel`, ricerca sul 1° e sul 2° turno, e svuotamento integrale dell'indice dopo potatura del fratello fallito).

### 2.3 `R-3` — Precisione `NaturalSourceIntent` su voti e note (`CHIUSO`)

- **Verificato (con valutazione diretta delle regex su tutti i casi positivi, negativi e 27 controesempi aggiuntivi, 0 errori):**
  - **Regola 88 (ex 87, `cv.grades`):** ristretta alla sola 1ª persona (`sono|son`) con preposizione (`in|a|nel|nella|nell'`), senza articoli nudi `la|il|l'|le|i`, e coda ancorata a `\s*$`. Tutti i falsi positivi enciclopedici (`"Com'è andata la storia del Titanic?"`, `"Come è andata la storia tra Italia e Francia?"`, `"Come è andata l'economia nel 2025?"`, `"Com'è andata la musica negli anni 80?"`, `"Com'è andata l'arte rinascimentale?"`, `"Come è andato il diritto romano?"`) restano chiusi; `"come sono andato in matematica?"` e varianti con periodo/verifica continuano a funzionare.
  - **Regola 89 (ex 88, `cv.grades`):** `scritto|orale|esame|esami` ora richiedono una `$SUBJECT` oppure `esame (scolastico|di stato|di maturità)`, con coda ancorata `(?:$TIME|$SCHOOL|quest'anno)?\s*$`. `"com'è andato l'esame della patente?"`, `"com'è andato l'esame della patente oggi?"` e `"com'è andato l'esame del sangue ieri?"` restano chiusi; `"com'è andata la verifica di storia?"`, `"come sono andata nella verifica di storia?"`, `"com'è andato l'esame di maturità?"` continuano ad aprire `cv.grades`.
  - **Regola 90 (ex 89, `cv.grades`):** rimossa la 3ª persona (`va|vanno|stanno andando`) e ancorata la coda a `\s*$`. `"Come va in inglese questa parola?"`, `"Come va in spagnolo il verbo ser?"`, `"Come va in fisica un pendolo?"`, `"Come vanno in economia i mercati oggi?"` restano chiusi; `"come vado in matematica?"` e `"come sto andando in fisica?"` funzionano.
  - **Regole 120 e 123 (ex 118 e 121, `cv.notes`):** rimosso `.*$TIME`, sostituito con 0–2 complementi diretti scolastici/temporali ancorati a `\s*$`. `"ho preso note oggi durante la riunione?"`, `"abbiamo preso note durante la riunione di ieri?"`, `"ho preso delle note ieri su Pampa Notes"` e `"quante note ho preso durante la riunione?"` restano chiusi; `"ho preso note?"`, `"ho preso note oggi?"`, `"ho preso una nota in matematica ieri?"` e `"quante note ho preso?"` continuano ad aprire `cv.notes`.
  - Tutti i controesempi sono presenti in `NaturalSourceIntentTest.kt:80-85, 90, 98-100`.

### 2.4 `N-1`, `N-5`, `N-6` (`CHIUSI` sul codice; `N-1` scopre `R-4` nei test)

- **`N-1` (`ConversationsRepository.kt:911-916`):** `phoneUtilityTurn` ora controlla `outcome != "ok"`, `traces.any { !it.ok } || log.tools.any { !it.ok }` e l'unione `(traces.map { it.name } + log.tools.map { it.name }).distinct()`. `UtilityChatsTest.failedToolTraceDoesNotHideChat` (`:318-329`) copre il caso `ok = false`. In produzione il comportamento è corretto (un tool effimero riuscito via `ToolText.output` ha `result = null` e testo non `"errore"`, quindi `ok = true`), ma il controllo fa emergere il difetto preesistente nel test `UtilityChatsEngineTest.modelTorchTurnSkipsTitleThenPromotes` (`R-4`).
- **`N-5` (`NaturalSourceIntent.kt:81, 92-94, 125`):**
  - `prossim[aeio]` su riga 81 copre `"quando sono le prossime verifiche?"` e `"quando ho i prossimi compiti?"`.
  - Le regole 92–94 separano i gruppi opzionali materia e periodo/`a scuola`, coprendo `"che media ho a scuola?"`, `"qual è la mia media a scuola?"`, `"che media ho in matematica nel primo quadrimestre?"`, `"che media ho in matematica quest'anno?"`.
  - La regola 125 aggiunge il ramo possessivo `(?:il mio|la mia|i miei|le mie) ... più ascoltat[oaie]`, coprendo `"qual è il mio artista più ascoltato?"` senza aprire `"qual è l'artista più ascoltato al mondo?"`.
- **`N-6` (`ResearchQuestionPlanner.kt:19, 23, 29`):** normalizzazione degli apostrofi tipografici (`’`, `‘`, `` ` `` → `'`) in `refusal()` e aggiunta di `dati scolastici` sia ai rifiuti senza verbo (`senza ...`) sia al dominio `cv`, coperti dai due nuovi casi in `NaturalSourceIntentTest.explicitRefusalsStillWin` (`:123`).

---

## 3. Rilievi Giro 2

### BLOCCANTI

Nessuno.

---

### DA CORREGGERE

#### `R-4` · `UtilityChatsEngineTest.modelTorchTurnSkipsTitleThenPromotes` fallisce a runtime dopo il controllo `ok` di `N-1`

- **Dove:**
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/runtime/UtilityChatsEngineTest.kt:67-82`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/ConversationsRepository.kt:911-916`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/device/SystemTools.kt:41-49`
- **Perché fallisce:**
  1. In `modelTorchTurnSkipsTitleThenPromotes`, `HistoryHarness` usa `ai = AiSettings(enabled = true, modelStyle = AiModelStyleChoice(freeOnly = true))` (`HistoryHarness.kt:105`), in cui `actionsEnabled` ha default **`false`** (`AiSettingsStore.kt:126`).
  2. Il test fa emettere al modello finto `HistoryHarness.toolCall("torcia", """{"stato":"on"}""")` (`UtilityChatsEngineTest.kt:72`). `TorciaTool.run` (`SystemTools.kt:43`) invoca subito `ctx.requireActions()` (`PampaiToolContext.kt:157-159`), che con `actionsEnabled == false` restituisce `ToolOutput(ACTIONS_OFF, result = ToolResultDetails(ToolOutcome.ERROR, ...))`.
  3. Anche impostando `actionsEnabled = true`, `TorciaTool.run` (`SystemTools.kt:44-46`) chiama `CameraManager.cameraIdList`, che in Robolectric (`ShadowCameraManager`, SDK 35) è vuoto senza configurazione esplicita (`shadowOf(cameraManager).addCamera(...)`), restituendo comunque `ToolOutput.error("questo telefono non ha un flash")` (`ToolOutcome.ERROR`).
  4. Sia `TracedTool` (`ToolSupport.kt:230`: `PampaiToolTrace.ok`) sia `AiOrchestrator` (`AiOrchestrator.kt:1156`: `ToolTrace.ok` in `log.tools`) registrano quindi **`ok = false`**.
  5. Prima di `895cea76` il test passava solo perché `phoneUtilityTurn` ignorava `ok`. Ora `ConversationsRepository.kt:913` (`if (traces.any { !it.ok } || log.tools.any { !it.ok }) return false`) restituisce **`false`**, quindi `isUtilityOnly(cid)` è `false` e le asserzioni alle righe 78–81 (`assertTrue(h.conversations.isUtilityOnly(cid))`, `observeConversations().isEmpty()`, `titleCalls() == 0`, `!autoTitled`) **falliscono**.
- **Correzione proposta:**
  - **Opzione A (consigliata, senza dipendere da shadow fotocamera):** in `modelTorchTurnSkipsTitleThenPromotes` usare uno strumento effimero che riesce nativamente in Robolectric, es. `volume` con `{"livello":"su"}` insieme a `h.ai = h.ai.copy(actionsEnabled = true)` (o `volume` `{}` / `batteria` `{}`), e aggiungere `assertTrue(run.tools.single().ok)` alla riga 77 così il test verifica realmente un turno riuscito.
  - **Opzione B (mantenendo `torcia`):** aggiungere `h.ai = h.ai.copy(actionsEnabled = true)` e configurare una fotocamera con `CameraCharacteristics.FLASH_INFO_AVAILABLE = true` tramite `Shadows.shadowOf(context.getSystemService(CameraManager::class.java))` + `ShadowCameraCharacteristics.newCameraCharacteristics()`, più `assertTrue(run.tools.single().ok)`.

---

### NOTE (non bloccanti)

1. **`N2-1` · `UtilityChatsEngineTest.inFlightUtilityChatProtectedFromCleanup` (`:114-142`):** la coroutine lanciata in `AssistantRuntime.init` (`AssistantRuntime.kt:236-244`) su `Dispatchers.Default` non è sincronizzata esplicitamente prima della creazione di `inFlight` e `abandoned` (`:130-136`). In pratica finisce su DB vuoto prima che `h.ask(...)` + `h.settle()` completino, ma sotto forte carico CPU potrebbe teoricamente girare fra riga 134 e riga 138. Eventualmente è facile renderla deterministica o creare `runtime` dopo aver popolato le due chat e selezionato `inFlight` (o accodare subito `submitIfCurrent`).

---

## 4. Azione richiesta prima del merge

1. **Chiudere `R-4`:** aggiornare `UtilityChatsEngineTest.modelTorchTurnSkipsTitleThenPromotes` affinché lo strumento effimero chiamato dal modello termini con `ok = true` in Robolectric (e verificare `assertTrue(run.tools.single().ok)`), poi eseguire i test Gradle di `:core-assistant` a conferma del verde.
