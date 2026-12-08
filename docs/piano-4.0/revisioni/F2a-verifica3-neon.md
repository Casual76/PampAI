# F12.pampai.2a · Verifica giro 3 (micro-delta finale) — Critico indipendente #2 (Gemini 4 Neon)

- **Sottofase:** F12.pampai.2a (micro-delta di chiusura Giro 2)
- **Worktree:** `D:\t3-worktrees\pampai\f12-2a` (sola lettura su codice e test; nessuna modifica a file di produzione o di prova)
- **Commit verificato:** `0a4bf1ca747d7b08ad79f2d10aa292607f3d1b51` · **Genitore:** `9083da84bb93fb64b4ea44f37e5ad9dab8459835` · **Base ramo:** `46b981f`
- **Diff esaminato:** `git diff 9083da8..0a4bf1c` (4 file di codice/test + 2 verbali Giro 2; +316 / −33 righe complessive), contesto integrale dei file toccati e delle relative API di `engine/` R35 (`5616b73c29e1872aaee6a30436ce9ab4d1bf52db`).
- **Stato esecuzioni:** **Gradle NV · dispositivo NV** (la suite `--rerun` su `0a4bf1c` gira in parallelo sulla Cloud VM). `local.properties` e segreti mai letti né stampati.
- **Verdetto:** **`SI UNISCE`** (**0 Bloccanti**, **0 nuovi Non bloccanti**)

---

## 1. Controlli meccanici

| Controllo | Esito | Evidenza |
|---|---|---|
| `git diff --check 9083da8..0a4bf1c` e `46b981f..0a4bf1c` | OK | Exit 0, zero anomalie whitespace o marker di conflitto |
| Stato worktree e file nel micro-delta | OK | Working tree pulito; diff limitato ai 4 file di codice/test (`AssistantEngine.kt`, `AssistantRuntime.kt`, `LongHistoryEngineTest.kt`, `ThinkingChoiceWiringTest.kt`) + 2 verbali Giro 2 |
| Gitlink `engine/` e stato submodule | OK | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (`git ls-tree` e `git -C engine rev-parse HEAD` allineati, `git -C engine status --short` vuoto) |
| File invarianti (`7.json..13.json`, `engine.properties`, `docs/piano-4.0/piano.md`) | OK | Invariati sia in `9083da8..0a4bf1c` sia sull'intero ramo `46b981f..0a4bf1c` (unico schema aggiunto nel ramo: `core-assistant/schemas/.../14.json`) |
| Compilabilità statica del micro-delta | OK | Tutte le firme, gli import, i parametri nominati e i tipi verificati contro i sorgenti reali dell'app e di `engine/` R35 |

---

## 2. Verifica puntuale del micro-delta (`9083da8..0a4bf1c`)

### 2.1 B-02 / B2-1 — `ThinkingChoiceWiringTest.verifyNewKeyKeepsExplicitThinking`

- **File:** `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/settings/ThinkingChoiceWiringTest.kt:10, 124-147`
- **Compilabilità contro R35:**
  - `import dev.antigravity.fluidengine.ai.keys.applyModelStyle` (`:10`) risolve alla top-level `suspend fun AiSettingsStore.applyModelStyle(choice: AiModelStyleChoice, catalogues: Map<ProviderId, ModelCatalogue>, providers: Collection<ProviderId>)` (`engine/engine-ai/.../keys/AiModelStyle.kt:328`), invocata in `runBlocking` con `(AiModelStyleChoice, Map<ProviderId, ModelCatalogue>, Set<ProviderId>)` (`:138`). ✔
  - `VerifyResult.Ok(catalogue = geminiCat, keyInfo = null, chosenDefault = "gemini-2.5-flash", chosenIsFree = true)` (`:130-135`) corrisponde esattamente alla `data class Ok(val catalogue: ModelCatalogue, val keyInfo: OpenRouterKeyInfo?, val chosenDefault: String?, val chosenIsFree: Boolean)` (`engine/engine-ai/.../keys/AiKeyVerifier.kt:34`). ✔
  - `ModelInfo.supportsTools` è `true` di default (`engine/engine-ai/.../provider/Model.kt:263`); `AiSettings.chatModel(ProviderId): String?` (`AiSettingsStore.kt:169`) e `AiSettings.thinking: ThinkingLevel` (`AiSettingsStore.kt:147`) compilano con le firme esatte. ✔
- **Efficacia e discriminazione di NB-05:**
  - `settings.applyModelStyle(fastChoice, mapOf(ProviderId.GROQ to groqCat), setOf(ProviderId.GROQ))` (`:138`) calcola `plan(GROQ, groqCat, FAST)` (`chat = "openai/gpt-oss-20b"`, `deep = "openai/gpt-oss-20b"`, `thinking = LOW`) e salva `modelStyle = fastChoice` (`chosen == true`).
  - `settings.setThinking(ThinkingLevel.HIGH)` (`:139`) imposta il livello esplicito, con `pampai.current()` su `ThinkingChoice.EXPLICIT` (`:140`).
  - In `AssistantSettingsViewModel.saveAndVerify(ProviderId.GEMINI, "chiave-gemini-finta")` (`AssistantSettingsViewModel.kt:120-153`): `wasVerified == false`, `verifiedBefore == {GROQ}`, `AiModelStyles.current(current, GROQ, cat)` matcha `FAST` (non-null) ⇒ **`customBefore == false`**.
  - Entra quindi nel ramo `if (!customBefore)` (`:141-148`): `settingsStore.applyModelStyle(fastChoice, mapOf(GEMINI to geminiCat), listOf(GEMINI))` scrive `chatModel(GEMINI) = "gemini-2.5-flash"` (diverso dal default `AiDefaults.GEMINI_CHAT = "gemini-3.6-flash"`) e abbassa `thinking` a `ThinkingLevel.LOW`; subito dopo `if (keepExplicit) settingsStore.setThinking(current.thinking)` (`:147`) ripristina `ThinkingLevel.HIGH`.
  - Le due asserzioni finali (`:145-146`) provano congiuntamente che `applyModelStyle` è stato davvero eseguito su `GEMINI` (`chatModel(GEMINI) == "gemini-2.5-flash"`) e che la guardia NB-05 preserva davvero `ThinkingLevel.HIGH` (togliendo la riga `:147` in `AssistantSettingsViewModel.kt`, il test fallirebbe leggendo `ThinkingLevel.LOW`). ✔

### 2.2 N2-1 — Preservazione `ToolRegistry.BUILT_IN` in `copyConversation.lastToolNames`

- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:1070`
- **Verifica:**
  ```kotlin
  lastToolNames = source.lastToolNames.filter { it in ToolRegistry.BUILT_IN || registry.find(it) != null }
  ```
  - `ToolRegistry.BUILT_IN` (`engine/engine-ai/.../tools/Tools.kt:368`) è `public val BUILT_IN: Set<String> = setOf(MORE_TOOLS, DEEP_MODEL, OPEN_CATEGORY, OPEN_GROUP, SEARCH_TOOLS)` e `ToolRegistry` è già importato in `AssistantEngine.kt`. ✔
  - In `AiOrchestrator.continued` (`AiOrchestrator.kt:1347-1360`), i built-in presenti in `next` mantengono la propria posizione nel prefisso (cache degli schemi intatta), mentre quelli non più offerti escono naturalmente perché `stillOffered` cerca solo in `registry.find(name)`. Gli strumenti di app scollegate (né in `BUILT_IN` né in `registry`) continuano a essere filtrati subito. ✔

### 2.3 NB-A — Ripristino `conversation.summary = previousSummary` in `dropUncommitted`

- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:299, 625, 773, 782, 802, 812, 820, 1147-1155`
- **Verifica:**
  - `var summaryBefore: dev.antigravity.fluidengine.ai.orchestrator.HistorySummary? = null` (`:299`) viene valorizzato a `conversation.summary` (`:625`) nello stesso punto in cui si fissa `turnBase = conversation.exchanges.size` (`:624`), immediatamente prima di `orchestrator.askWithRequestPreview` (nessuna mutazione precedente di `conversation.summary`). ✔
  - Se un errore avviene prima della riga `:624`, `turnBase == -1` e la guardia `if (base < 0) return` (`:1152`) impedisce di azzerare erroneamente `conversation.summary`. ✔
  - In tutti i catch (`ProviderAdmissionDenied`/`ProviderObserverFailure` `:773`, `CancellationException` `:782`, `AssistantFailure` `:802`, `Throwable` `:812`) e nel `finally` (`:820`, protetto da `turnBase >= 0`), `dropUncommitted(it, turnBase, summaryBefore)` rimuove gli scambi non salvati e ripristina `conversation.summary = previousSummary` (`:1154`) **prima** di qualunque `closeFailed` / `keepCached`. ✔
  - Sul percorso riuscito, `turnBase = -1` (`:675`) avviene subito dopo il commit atomico di `turnPrivacy.commit` (prima di `ensureActive()` e prima della pubblicazione in `memoryConversations`), quindi `finally` non ripristina mai un riassunto salvato; in caso di fallimento dentro `turnPrivacy.commit`, la transazione Room fa rollback, `turnBase >= 0` resta vero e `dropUncommitted` riallinea RAM e disco. Un riassunto nato in un turno fallito non blocca più `summary != summaryBefore` al turno riuscito successivo. ✔

### 2.4 N2-2 — Propagazione di `locked = true` a `preflight` e salto di `replayContext`

- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:284, 307`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantRuntime.kt:572`
- **Verifica:**
  - In `AssistantEngine.answer`, `locked` include sia `request.locked` sia `screen.current?.lockscreen == true` su `Surface.SESSION` (`:284`). Alla riga `:307`:
    ```kotlin
    preflight(if (locked && !request.locked) request.copy(locked = true) else request)
    ```
    propaga `locked = true` anche quando il blocco proviene dallo snapshot dello schermo (`AssistantRequest` è `data class` con `val locked: Boolean = false`, `AssistantRuntime.kt:57, 84`). I chiamanti `SessionController.askPrepared` (`:269-270`) e `SessionController.startVoice` (`:297`) passano già `locked = locked`. ✔
  - In `preflightAssistantRequest` (`AssistantRuntime.kt:572`):
    ```kotlin
    val replay = request.conversationId?.takeUnless { request.locked }?.let { conversations.replayContext(it, request.anchor, request.attachments) }
    ```
    Quando `request.locked == true`, `replay` è `null` e `conversations.replayContext` non viene mai invocato: zero letture da disco degli allegati della storia sbloccata, zero invocazioni dell'helper visivo su immagini sbloccate e nessun blocco indebito su modelli solo-testo da lockscreen; restano validati solo gli eventuali `request.attachments` del turno corrente (`:573-575`). ✔

### 2.5 N2-3 — Rafforzamento test in `LongHistoryEngineTest.kt`

- **File:** `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/runtime/LongHistoryEngineTest.kt:382-457`
- **Verifica `fencedErrorNeverPollutesCachedBranch` (`:382-428`):**
  - Dopo il Turno 1 (`memMap[cid]` vivo su `leaf1`, `cachedConv.exchanges.size == 1`), il Turno 2a (`:409-417`) parte direttamente a cache viva (`existingCache.leafId == started.historyLeafId`): lo stream emette `"RISPOSTA-ABORTITA-B1"` + `finish()` revocando il grant `"g-b1"`, così `AiOrchestrator` termina accodando lo scambio #2 sulla copia e il controllo post-stream lancia `TurnPrivacyInvalidated`.
  - Le asserzioni a `:416-417` verificano **dopo l'append** che `cachedConv.exchanges.size == 1` (l'oggetto in cache non è stato mutato sul posto) e `memMap[cid] == null` (voce fenced rimossa); il Turno 3 (`Anchor.Regenerate`) conferma che `"RISPOSTA-ABORTITA-B1"` non contamina il ramo. Esercita esattamente il meccanismo post-append su cache viva di B-01/B1. ✔
- **Verifica `duplicateAttachmentsAndMissingLastFile` (`:430-457`):**
  - Aggiunge `doc = PendingAttachment(AttachmentKind.DOCUMENT, "application/pdf", "segreto-non-fidato.pdf", ...)` (`:438`), il cui `ContentPart.Document.displayName` è `"segreto-non-fidato.pdf"` (`Model.kt:29`, salvato nel riferimento `AttachmentRef` in `ExchangeCodec.encode` a `LongHistory.kt:229`).
  - Verifica 3 `AttachmentRef` con 3 `attachmentId` distinti (`:449-450`), elimina i file su disco (`:452`), rilegge con `repo.branch(cid, null)` su scambio con `fence = "f99"` e controlla che tutte le parti ripieghino su `ContentPart.Text` senza contenere `"segreto-non-fidato.pdf"` (`:455-456`): fallirebbe senza la guardia NB-03 a `ConversationsRepository.kt:707`. ✔

---

## 3. Rilievi residui

- **Bloccanti:** nessuno.
- **Nuovi Non bloccanti nel micro-delta:** nessuno.
- **Note già accodate dai giri precedenti (non bloccanti per l'unione):** NB-06/N2-4 (UX «Automatico» con `ThinkingChoice.STYLE` e condivisione `styleLock` con `ChatViewModel.setThinking`), test dedicato per N2 (`modelPolicy.helper != null` su `exchange.messages`) e NB-D (filtro gruppi app collegate per `id` in `copyConversation`).

---

## 4. Verdetto finale

**`SI UNISCE`**

*(Gradle NV · dispositivo NV — verdetto basato su audit statico integrale del micro-delta `9083da8..0a4bf1c`, dei file completi coinvolti e di `engine/` R35 `5616b73c`; unione subordinata all'esito verde della suite `--rerun` su `0a4bf1c` sulla Cloud VM.)*
