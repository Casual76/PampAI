# Revisione indipendente (Critico 2 · Gemini 4 Neon `xhigh`) — F12.pampai.4a1

## Verdetto: **NON SI UNISCE**

- **Worktree revisionato (sola lettura):** `D:\t3-worktrees\pampai\f12-4a1`
- **Ramo / delta:** `f12/4a1-ospite` (`262c310..ae4d88c`, 7 commit; ultimo commit codice `695aa65`)
- **Engine verificato:** Fluid Engine R34 `31ca700a22961fd754039b8b94b7e4f98695a6f6` (intatto)

### Sintesi
L'architettura complessiva di `.4a1` è pulita, ben separata dalla chat dell'utente (`AssistantRuntime`/`AssistantEngine` non vengono toccati né interrotti), lo schema Room `8 → 9` e gli artefatti (manifest fusi, APK firmati, R8 `prova`, 908 test XML) sono autentici e coerenti, e gran parte delle fondamenta di `untrustedContract = 1` (`TracedTool : DelegatingAiTool`, `AiAssistWriting.turn`, esecuzione nella stessa coroutine con `FluidUntrusted`, strada effimera senza testo in DB/WAL/log) è impostata correttamente.

Tuttavia l'audit diretto sul codice reale ha fatto emergere **2 difetti Bloccanti** (due percorsi reali di produzione rotti al 100%: **ClasseViva Expressive** come chiamante e **OpenRouter con `openRouterFallbacks`** configurati) e **3 difetti Gravi** (troncamento silenzioso dello streaming in `TextForwarder`, crash/DoS del processo principale su `AssistGateActivity` con intent malformato, e mancata risalita della catena `group.parent` + fail-open in `AssistToolTable.isRead`), oltre a 4 rilievi Medi e 1 Basso. Vanno risolti e coperti da prove mirate prima dell'unione.

---

## Rilievi

### 1. [Bloccante] ClasseViva Expressive (e Fluidify) falliscono il 100% delle letture in `AssistExecutor` (`TURN_READ_CONTEXT_REQUIRED`)
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistCatalog.kt:28-32`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:104-106,173`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/RemoteCatalogs.kt:139-140,165`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/SourceBridgePolicy.kt:25-26,88-100`
- **Problema:** In produzione `RemoteCatalogs.prepareHost` monta tutti i `RemoteToolSet` dentro `SourceBridgeCalls(calls, gated)` e li espone in `MountedCatalog.rawSets`. Per le due fonti protette da `SourceBridgePolicy.protectedSource(catalog)` — **ClasseViva Expressive** (`dev.antigravity.classevivaexpressive`, `.debug`, dominio `cv`) e **Fluidify** (`dev.pampa.fluidify`, `.debug`, dominio `fluidify`) — `SourceBridgeCalls.run` richiede obbligatoriamente `currentCoroutineContext()[TurnPrivacy]` su **ogni lettura** (`!write && !boundedReceipt`), restituendo altrimenti `sourceFailure("TURN_READ_CONTEXT_REQUIRED")`.
  `AssistExecutor` usa direttamente `mounted.rawSets` ma non installa mai `TurnPrivacy` nel `CoroutineContext`.
- **Scenario di fallimento concreto:**
  1. **ClasseViva Expressive** (una delle app target principali del protocollo 3, citata esplicitamente in `F4a1-brief.md` § 1 e `piano.md`, e presente in `AiAssistPolicy.DEFAULT` con `AllScopes`) invia una domanda via `PampaiAssistHost` con `tools = caller`, `caller_only` o `untrusted = true` (es. «Qual è la mia media in matematica?»). `AssistCatalog` offre al modello `cv_voti`, `cv_compiti`, ecc.; il modello li chiama e **ogni singola chiamata fallisce con `TURN_READ_CONTEXT_REQUIRED`**.
  2. Quando un'altra app fidata (es. Fluid Weather o Pampa Notes) chiede con `tools = caller`, `AssistCatalog` offre comunque nel catalogo del modello tutti gli strumenti di lettura di ClasseViva e Fluidify (che appartengono a fonti private protette da `SourceBridgePolicy` / `SourceGrant`), consumando token e giri solo per fallire con `TURN_READ_CONTEXT_REQUIRED`.
  3. Le prove non se ne sono accorte perché `AssistTestKit.TwoApps` monta solo `Fluid Weather` (`meteo`) e `Fluid Transit` (`bus`) tramite `RemoteToolSet.of(FakeBridge(), ...)` senza passare da `RemoteCatalogs.prepareHost` / `SourceBridgeCalls`.
- **Correzione:**
  - Per le letture **di altre app** (`tools = caller`, `base` non del chiamante): escludere esplicitamente le fonti protette (`SourceBridgePolicy.protectedSource(remote.catalog)`) da `AssistToolTable.admits` (coerente con PA-21 e col confine dei `SourceGrant`: un'altra app non può leggere voti ClasseViva o libreria Fluidify senza il flusso `TurnPrivacy`).
  - Per le letture **dell'app chiamante stessa** (es. ClasseViva che chiede ad Aria i propri dati col proprio consenso `assist`): montare un canale `BridgeCalls` dedicato/privo del gate `TurnPrivacy` per gli strumenti dell'app chiamante (mantenendo `ProvaWrites.guard` e il controllo di sola lettura `AssistToolTable` + `AiAssistToolRules.Guarded` + `FluidUntrusted`), oppure esporre in `MountedCatalog` il `RemoteToolSet` con `BridgeCalls` diretto solo per il proprio chiamante, e aggiungere una prova con `RemoteCatalogs.prepareHost` su ClasseViva (`dev.antigravity.classevivaexpressive`).

### 2. [Bloccante] OpenRouter con `openRouterFallbacks` configurati fallisce ogni domanda con `MODEL_NOT_ALLOWED` (mappato erroneamente a `LimitReached`)
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:92,173,186-190`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/RuntimeBudgetCoordinator.kt:133-138`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/ProviderFactory.kt:93-101,116-123`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/OpenRouterProvider.kt:85-87`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/ProviderAttemptLifecycle.kt:134,140`
- **Problema:** `AssistExecutor` ottiene i provider tramite `providers.ordered(ProviderFactory.Kind.CHAT)` senza azzerare `openRouterFallbacks` (a differenza di `AssistantEngine.kt:913` e `ResearchModel.kt:38`, che usano `settings.copy(openRouterFallbacks = emptyList())`).
  Quando l'utente ha configurato almeno un modello di riserva OpenRouter nelle impostazioni (`AiSettings.openRouterFallbacks`), `OpenRouterProvider` aggiunge `"models": [chatModel, fallback1, ...]` nel payload JSON; `ProviderWireAttempt.begin` popola `attempt.modelCandidates` con tutti i modelli dell'array; `RuntimeBudgetCoordinator.Adapter.beforeAttempt` rifiuta qualunque richiesta in cui `attempt.modelCandidates.any { it != (identity?.model ?: wire.model) }` lanciando `ProviderAdmissionDenied("MODEL_NOT_ALLOWED")`.
  Inoltre `AssistExecutor.kt:187-189` traduce **tutti** i `ProviderAdmissionDenied` diversi da `FREE_ONLY` in `AiAssistError.LimitReached` (inclusi `MODEL_NOT_ALLOWED`, `UNBOUNDED_INPUT`, `NO_GLOBAL_WINDOW`, `APP_EXECUTION_CONTEXT_REQUIRED`), mostrando all'app un falso errore di quota/rate-limit.
- **Scenario di fallimento concreto:** Qualsiasi utente con OpenRouter come primo provider verificato e almeno un modello in `openRouterFallbacks` (fino a 2 configurabili in Impostazioni → Modelli) invia una domanda da qualsiasi app Pampa → `beforeAttempt` lancia `ProviderAdmissionDenied("MODEL_NOT_ALLOWED")` prima ancora di aprire il socket → `AssistExecutor` esce con `AiAssistError.LimitReached` (e, visto che `ProviderAdmissionDenied` è una `CancellationException` e `pinProvider = true`, non prova nemmeno il secondo provider). Il 100% delle domande delle app fallisce.
- **Correzione:**
  - Costruire i provider per `AssistExecutor` passando `settings.copy(openRouterFallbacks = emptyList())` a `ProviderFactory.build(id, ...)` sui provider verificati nell'ordine di `settings.chatOrder` (mantenendo `freeOnly::wrap`), come già fatto in `AssistantEngine` e `ProviderResearchModel`.
  - In `AssistExecutor.kt:186-190`, mappare a `AiAssistError.LimitReached` **solo** le ragioni di quota/cooldown (`CAP_EXCEEDED`, `MONEY_CAP_EXCEEDED`, `COOLDOWN`), a `NotReady` `FREE_ONLY`, e a `Failed` tutti gli altri `ProviderAdmissionDenied`.
  - Aggiungere un test con `ProviderFactory` + `OpenRouterProvider` reale su `TinyHttpServer` con `openRouterFallbacks` non vuoto e `freeOnly = true/false`.

### 3. [Grave] `TextForwarder` tronca silenziosamente la coda della risposta in streaming su whitespace iniziale o normalizzazioni di `ChipParser`
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:162-178,230-250`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/orchestrator/AiOrchestrator.kt:768,968,1921-1927,2220-2230`
- **Problema:** Quando `registry.tools.isEmpty()` (tutte le chiamate `tools = none`, `rewrite`, `summarize`, e app senza strumenti), `AiOrchestrator` pubblica in streaming il buffer grezzo `text.toString()` su `state: MutableStateFlow<AssistantState>` (`AssistantState.Answering`). `TextForwarder.publish` accumula quel testo grezzo in `sent` e invia i delta a `sink.text`.
  Al termine di `orchestrator.ask(input, state)`:
  1. `finally { progress.cancel() }` cancella subito il collector prima che possa necessariamente leggere l'ultimo `AssistantState.Answering` (conflato dallo `StateFlow`).
  2. `AssistExecutor.kt:178` chiama `text.finish(result.answer)`, ma `result.answer` è passato attraverso `outcome.text.trim()` (`AiOrchestrator.kt:768`) e `ChipParser.extract` (`AiOrchestrator.kt:2229`), che rimuove spazi/newline iniziali e finali, `[ \t]+\n`, `\n{3,}` e marcatori `[[...]]`.
  3. Se il prefisso già inviato in `sent` conteneva anche un solo `\n` iniziale (comunissimo su Qwen/Gemini/Llama), uno spazio prima di `\n` o tre newline consecutive, `result.answer.startsWith(sent)` in `TextForwarder.publish` (riga 234) è **`false`**: `finish` esce senza fare nulla e **tutti i caratteri dell'ultimo pezzo conflato vanno persi per sempre**.
- **Scenario di fallimento concreto:** Una domanda `tools = none` (o `rewrite`/`summarize`) riceve dal modello `"\nEcco il riassunto della "` (inviato a `sink.text`, `sent = "\nEcco il riassunto della "`) seguito dagli ultimi chunk `"riunione di ieri."` prima della chiusura dello stream; `progress` viene cancellato prima di leggere l'ultimo valore dello `StateFlow`; `result.answer` è `"Ecco il riassunto della riunione di ieri."` (senza `\n` iniziale); `text.finish(result.answer)` fallisce `startsWith(sent)` e restituisce all'app solo `"\nEcco il riassunto della "` troncata a metà frase.
- **Correzione:** Dopo `orchestrator.ask(input, state)` e prima/dopo `progress.cancel()`, svuotare prima il parziale grezzo finale `(state.value as? AssistantState.Answering)?.partial?.let(text::publish)` (che condivide esattamente lo stesso prefisso grezzo di `sent`), e solo se `sent.isEmpty()` inviare `result.answer` (o normalizzare/trimmare il prefisso iniziale in `publish` coerentemente con `finish`). Aggiungere una prova di streaming con `\n` iniziale e conflazione `StateFlow`.

### 4. [Grave] `AssistGateActivity` (`exported=true`, senza permesso) crasha su Intent malformato da app non fidate (`BadParcelableException` DoS)
- **File e righe:**
  - `app/src/main/AndroidManifest.xml:150-164`
  - `app/src/main/kotlin/dev/pampa/pampai/assist/AssistGateActivity.kt:45-56,78-86`
  - `engine/engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistChatLink.kt:43-47`
- **Problema:** `AssistGateActivity` è `android:exported="true"` senza alcun `android:permission` (giusto per il protocollo, perché verifica `callingPackage`). Tuttavia:
  - In `consent(host)` (riga 48): `flow.begin(caller, AiAssistConsent.wantsPage(intent), AiAssistConsent.wantsFile(intent))` valuta `intent.getBooleanExtra(...)` **anche quando `caller == null`** (app non fidata o senza `startActivityForResult`), scatenando `Bundle.unparcel()` sull'intero `Bundle` degli extra!
  - In `openChat(host)` (riga 79): chiama `AiAssistChatLink(host).resolve(this)`, che a sua volta legge `intent.getStringExtra(EXTRA_CHAT)` prima di scartare `caller == null` e senza `try/catch`.
- **Scenario di fallimento concreto:** Una qualsiasi app terza non fidata installata sul telefono lancia `startActivity` su `dev.pampa.pampai/.assist.AssistGateActivity` con azione `ASSIST_CONSENT` o `OPEN_ASSIST_CHAT` e un extra `Parcelable` personalizzato non presente nel classloader di PampAI → `Bundle.unparcel()` lancia `BadParcelableException` non gestita → crash immediato del **processo principale** di PampAI (interrompendo chat utente e domande di altre app in corso).
- **Correzione:**
  - In `consent(host)`: verificare subito `val caller = AiAssistConsent.callerOf(this, host.policy) ?: return close(RESULT_CANCELED)` prima di leggere qualsiasi extra; leggere `wantsPage`/`wantsFile` dentro `runCatching { ... }.getOrElse { return close(RESULT_CANCELED) }`.
  - In `openChat(host)`: calcolare `val caller = AiAssistConsent.callerOf(this, host.policy)` e leggere `EXTRA_CHAT` solo se `caller != null` e dentro `runCatching`, passando i due valori a `AiAssistChatLink(host).resolve(caller, chatId)`.
  - Aggiungere prove in `AssistGateActivityTest` per intent con `BadParcelableException`.

### 5. [Grave] `AssistToolTable.isRead` non risale la catena `group.parent` nei cataloghi remoti e fa fail-open su gruppo assente/sconosciuto/ciclico
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistToolTable.kt:41-48,71-81`
  - Confronto nello stesso repo: `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/ProvaWrites.kt:69-81`
- **Problema:**
  1. Alla riga 46: `if (base is RemoteTool<*> && base.catalog.groups.any { it.id == base.info.group && it.action }) return false` controlla solo il gruppo diretto `base.info.group`, **senza** risalire `group.parent`. Se un'app remota organizza le scritture in sottogruppi sotto un gruppo padre con `action = true`, `isRead` restituisce `true` (anche su domande `untrusted = true`, poiché `AiAssistToolRules.reads` nell'engine controlla solo i 4 flag dello strumento e non i gruppi remoti!).
  2. Se `base.info.group` è vuoto, sconosciuto in `base.catalog.groups` o ciclico, `any { ... }` è `false` → `isRead` fa **fail-open** (`true`) invece di fail-closed (`false`), contravvenendo a «Nel dubbio: no» e a quanto già correttamente implementato in `ProvaWrites.groupWrites`.
  3. In `chain(tool)` (righe 71-81), se una catena di `AiToolWrapper` supera `MAX_DEPTH` (`8`) o ha un ciclo, `chain` si ferma sull'ottavo involucro anziché rifiutare lo strumento.
- **Scenario di fallimento concreto:** Un catalogo remoto espone un gruppo `azioni` (`action = true`) con un sottogruppo figlio `invio` (`parent = "azioni"`, `action = false`) contenente un tool che eredita la qualifica d'azione dal gruppo padre: `AssistToolTable.isRead` e `AssistCatalog` lo ammettono come lettura sia su `tools = caller`/`caller_only` sia su `untrusted = true`.
- **Correzione:** Portare in `AssistToolTable.isRead` la stessa logica fail-closed di `ProvaWrites.groupWrites` (risalita completa di `parent` con set `visited` per cicli, ritorno `false` su gruppo vuoto/sconosciuto/ciclico) e restituire `false` se al termine di `chain(tool)` l'ultimo elemento è ancora `AiToolWrapper`. Aggiungere test dedicati in `AssistToolTableTest`.

### 6. [Medio] `AssistHistoryStore`: race condition tra `record` e `delete`/`deleteApp`/`clear` + errori solo su Logcat
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistHistoryStore.kt:43-79,131-137`
- **Problema:**
  1. `record(entry)` lancia coroutine indipendenti su `Dispatchers.IO` senza serializzazione né backpressure, mentre `delete`, `deleteApp` e `clear` eseguono direttamente `withContext(io) { dao().delete...() }` senza attendere o accodarsi alle scritture già emesse.
  2. In caso di errore di scrittura su Room, `diagnostic(line)` scrive soltanto su `Log.w("AssistHistoryStore", line)` (Logcat di sistema), che non è visibile nella diagnostica di PampAI (cfr. `piano.md:427`: «un errore di scrittura si vede nella diagnostica»).
- **Scenario di fallimento concreto:** L'utente tocca «Dimentica l'app» (`.4a2` chiama `host.forget(pkg)` seguito da `historyStore.deleteApp(pkg)`): `host.forget` chiude la sessione in corso → `finish()` invoca `history.record(entry)` in modo asincrono su IO; subito dopo `deleteApp(pkg)` cancella le righe su un altro thread IO; pochi millisecondi dopo il `job` di `record` termina `dao().upsert(...)` e **fa ricomparire nella tabella `assist_history` una riga dell'app appena dimenticata**.
- **Correzione:** Serializzare tutte le operazioni mutanti (`record`, `delete`, `deleteApp`, `clear`) su un singolo dispatcher ordinato (`io.limitedParallelism(1)`) o su una coda/canale sequenziale (mantenendo `record` non bloccante), così ogni cancellazione avviene strettamente dopo le `record` già accodate e senza raffiche concorrenti su SQLite. Aggiungere un piccolo buffer/stato in memoria (`StateFlow<List<String>>`, senza testo utente) per rendere gli errori di scrittura leggibili dalla diagnostica UI in `.4a2`.

### 7. [Medio] `PampaiAssistHosting.memory(...)` bypassa `DataStartup` (PA-22)
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/PampaiAssistHosting.kt:29-42`
  - `engine/engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistHostProvider.kt:156-166`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/memory/MemoryVault.kt:104-117,447-451`
- **Problema:** A differenza di `assist_ask` (che controlla `host.ready()` prima di toccare DB/esecutore), `AiAssistHostProvider.memoryCall` non controlla `host.ready()` e chiama subito `PampaiAssistHost.memory(...)` → `PampaiAssistHosting.memory(...)` → `memoryInbox.get().handle(...)`. Dentro `MemoryVault.requireInbox()`, la guardia `ARCHIVE_DEFENSE_GUARD` chiama direttamente `database.get()`, aprendo `PampaiDatabase` fuori da `DataStartup`.
- **Scenario di fallimento concreto:** All'avvio a freddo del processo dal provider (o quando `DataStartup` è in `Running` o `Failed` per archivio corrotto/bloccato), una chiamata `memory_propose` da un'altra app forza l'apertura del database e della cassaforte memoria prima del completamento di `DataStartup` (o su archivio fallito), aggirando PA-22.
- **Correzione:** Iniettare `DataStartup` (o verificare `dataStartup.usable` / `readiness`) in `PampaiAssistHosting.memory(...)`: se `!dataStartup.usable`, restituire subito `AiMemoryProposalResult(AiMemoryProposalResult.OutcomeNotAllowed).toJson()` senza istanziare `memoryInbox` né toccare il DB.

### 8. [Medio] Conflitto di lingua in `AssistExecutor.systemPrompt` per `rewrite`/`summarize` + `sink.thinking()` spurio su `Working.forTool`
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:166,221-225`
  - `engine/engine-ai-bridge/src/main/kotlin/dev/antigravity/fluidengine/ai/bridge/assist/AiAssistWriting.kt:236-269`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/orchestrator/AiOrchestrator.kt:777-780`
- **Problema:**
  1. `systemPrompt` antepone sempre `"Lingua della risposta: ${call.language}."` anche quando `call.task.kind` è `rewrite` o `summarize` (entrambi attivi nel protocollo 3 per Mail, Notes, ClasseViva). `AiAssistWriting.writingRules` invece istruisce esplicitamente il modello con `"Keep the language of the text."`. Su un telefono in italiano che chiede di correggere/riassumere una mail in inglese, il modello riceve due istruzioni di sistema contraddittorie e tende a tradurre il testo in italiano.
  2. Alla riga 166, `is AssistantState.Classifying, is AssistantState.Working -> sink.thinking()` non distingue `Working` generico («thinking») da `AssistantState.Working.forTool(...)` (emesso dall'orchestratore alla riga 777 subito prima di `prepareToolExecution`): questo genera una chiamata `sink.thinking()` spuria (spesso recapitata dopo `sink.tool(...)` per asincronia dello `StateFlow`), sporcando la sequenza `AiAssistProgress.steps` dell'app chiamante.
- **Correzione:**
  - Aggiungere `"Lingua della risposta: ..."` in `systemPrompt` solo per `call.task.kind == AiAssistTask.KindAnswer` (per `rewrite`/`summarize`/`translate` la lingua la governa già `turn.system` di `AiAssistWriting`).
  - Alla riga 166, filtrare `is AssistantState.Working -> if (s.toolName == null) sink.thinking()`.

### 9. [Medio] Lacune e asserzioni deboli nei test nuovi di `.4a1`
- **File e righe:**
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/AssistSpendTest.kt` (assenza test `FreeOnlyGuard` e OpenRouter)
  - `app/src/test/kotlin/dev/pampa/pampai/assist/AssistGateActivityTest.kt:103-106`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/AssistHostTest.kt:140-151`
  - `app/src/test/kotlin/dev/pampa/pampai/assist/PampaiAssistHostTest.kt:98-103`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/AssistEphemeralTest.kt:58-108`
- **Dettagli:**
  1. **`FreeOnlyGuard` mai provato su `AssistExecutor`:** nessun test in `assist/` verifica che con `freeOnly = true` un modello a pagamento OpenRouter venga rifiutato prima della rete (e nessun test usa `ProviderFactory` reale).
  2. **`AssistGateActivityTest.consentAskWaitsForAnswer`** (righe 103-106) si limita ad `assertFalse(activity.isFinishing)`: non preme mai i pulsanti del dialogo (`Consenti`, `Senza la pagina`, `Non consentire`) per provare `decide(...)` → `RESULT_OK` + `AiAssistConsent.resultOf(...)` + salvataggio su `host.consents`, non prova Back/cancel (`RESULT_CANCELED`), non prova la rotazione (`recreate()`), non prova `Intent` malformati.
  3. **`AssistHostTest.notReadyUntilDataAndKeys`** (riga 150) controlla `kit.model.requests.size <= 1` **dopo** aver accettato l'ultima domanda asincrona invece di controllare `assertEquals(0, kit.model.requests.size)` **prima** di `enabled.value = true`: l'asserzione passerebbe persino se una delle 3 domande rifiutate avesse raggiunto il modello.
  4. **`PampaiAssistHostTest.memoryGoesToInbox`** (riga 101) avvolge `call(...)` in `runCatching { ... }` senza verificare la risposta JSON né il rifiuto per app `Denied` o `DataStartup` non pronto.
  5. **`AssistEphemeralTest`** non inserisce la sentinella in `AiAssistPage.lines` e usa `FakeModel` (mockk) anziché un provider vero su `TinyHttpServer`, quindi non esercita `ProviderWireAttempt`/`BudgetLedger` sul DB su file.

### 10. [Basso] Scelte secondarie e igiene
- **`pinProvider = true` in `AssistExecutor.kt:147`:** impedisce il failover al secondo provider verificato anche su `429` (`RateLimited`) o esaurimento gratuito OpenRouter (`FreeOnly`), casi in cui la spesa sul primo provider è certa e nulla; la protezione contro la spesa incerta è già garantita da `SpendFence` (condiviso tra tutti i provider).
- **Altri wrapper `AiTool` in PampAI (`LegacySourceReadGuard.kt:10`, `LockscreenPolicy.kt:70`):** non implementano `AiToolWrapper` / `DelegatingAiTool`. Oggi nessuno dei due può entrare in `AssistCatalog` (sono solo strumenti locali esclusi da `AssistToolTable`), quindi non violano la promessa 5 in `.4a1`, ma conviene uniformarli a `DelegatingAiTool` per coerenza.
- **`AssistGateActivity.kt:48` (`wantsFile(intent)`):** con protocollo 3 (`host.files == null`), passare `host.files != null && wantsFile` eviterebbe di mostrare il consenso file prima di `.4b` se un client inviasse manualmente quell'extra.

---

## Verifica delle 7 promesse di `untrustedContract = 1` (F8.123b/c/d)

| # | Promessa | Esito | Verifica sul codice reale |
|---|---|---|---|
| 1 | `call.rules.registry(...)` sul catalogo **grezzo** prima di `TracedTool`; tutti gli `allows*` rispettati (rete/web, memoria, connettori, telefono, precaricamento, router, azioni, conferme) | **Parziale** | Ordine `AssistToolTable` → `rules.registry(raw)` → `TracedTool` corretto (`AssistCatalog.kt:29-35`); `skipRouter = true`, `deferred = emptySet()`, `actionsEnabled = false`, `chipFilter = { false }`, niente memoria/connettori/telefono/web con `untrusted`. **Buco:** `AssistToolTable.isRead` non risale `group.parent` e fa fail-open su gruppo sconosciuto (**Rilievo 5**), e `SourceBridgeCalls` rompe le letture di ClasseViva (**Rilievo 1**). |
| 2 | Turno costruito con `AiAssistWriting.turn(call)`, nessuna doppia cornice, pronto per file | **OK** *(con nota)* | `AssistExecutor.kt:120,134,140` usa `AiAssistWriting.turn(call)` senza doppia cornice; confermato da `AssistExecutorTest.turnFramedOnceByEngine` e `AssistHostTest.pageNeedsConsentFirst`. (Nota non-sicurezza: conflitto lingua su `rewrite`/`summarize`, **Rilievo 8**.) |
| 3 | Tutto il lavoro nella coroutine di `execute(call, sink)` senza scope staccati che perdano `FluidUntrusted` | **OK** | `coroutineScope` + `budgets.foreground` (`withContext`) + `orchestrator.ask` conservano `FluidUntrusted` fino a provider e strumenti (`AssistExecutor.kt:162-177`); gli unici scope separati sono le scritture numeriche post-chiamata di `AssistUsage` e `AssistHistoryStore` (fuori dal turno). |
| 4 | `untrusted` persistito in `assist_history` e mai perso | **OK** | Colonna `untrusted INTEGER NOT NULL` in `AssistHistoryEntity`, `9.json`, `PampaiDatabase_AutoMigration_8_9_Impl`; round-trip in `AssistHistoryStore` e `AiAssistHost.historyEntry` provato in `AssistHostTest`, `AssistStoreTest`, `Migration8To9Test`. |
| 5 | `TracedTool` (e wrapper di PampAI) implementa `AiToolWrapper` (`wrapped = inner`), delega `run` (2 e 3 argomenti) e `describe`; stesso catalogo per l'intero turno | **OK** *(con nota)* | `TracedTool : DelegatingAiTool<PampaiToolContext>(inner)` (`ToolSupport.kt:203-213`) implementa `AiToolWrapper` e delega esplicitamente `describe`, `run(2)` e `run(3)` passando `ToolExecution`; `AssistExecutor` fotografa un unico `registry` per l'intero turno (`AssistExecutor.kt:104-106`). (Nota: `LegacySourceReadGuard` e `LockedVolume` non entrano in `AssistCatalog`, **Rilievo 10**.) |
| 6 | Lettori/ripieghi di PampAI mai in rete senza `allowsNetwork`; immagini dei risultati tool mai al modello come istruzioni | **OK** | Con `!allowsNetwork` nessun `WebTools` è ammesso; `webSearchViaProvider = false` (`AssistToolContexts.kt:76`); `attachmentFallback = { null }` (`AssistExecutor.kt:146`); `prepareToolParts = { emptyList() }` (`AssistExecutor.kt:154`, provato da `AssistExecutorTest.toolImagesNeverReachModel`). Nota per `.4a2`: la UI «Dalle app» dovrà rispettare la seconda metà della promessa (non caricare immagini/link remoti nelle risposte). |
| 7 | `Exchange.fence` preservato/ripristinato in `AssistExchanges` | **OK** | `AssistExchanges.restore` (`AssistExchanges.kt:13-18`) conserva `exchange` se fidato o con `fence` non vuoto, altrimenti svuota `question` e `messages`. In `.4a1` ogni domanda usa `Conversation` fresca a turno singolo (helper pronto per `.4b`/`.2a`, provato in `AssistExecutorTest.exchangeFenceRestored`). |

> **Nota su `untrustedContract = 1`:** una volta chiuso il **Rilievo 5** (fail-closed sulla catena `group.parent` e su `chain()` in `AssistToolTable`), tutte e 7 le promesse saranno pienamente meritate.

---

## Verifica diretta degli artefatti, build, R8, Room e fuori perimetro

| Controllo | Esito | Evidenza verificata su disco |
|---|---|---|
| **Test XML** (`D:\pampai-build\f12-4a1\{core-assistant,feature-assistant,app}\test-results\testDebugUnitTest\`) | **OK** | `:core-assistant` 96 XML / 681 test (12:16:43–12:16:44); `:feature-assistant` 28 XML / 142 test (12:16:48); `:app` 12 XML / 85 test (12:17:14). **Totale 136 XML, 908 test, 0 fallite, 0 errori, 0 saltate, 0 stale** rispetto all'ultimo commit codice `695aa65` (12:13:26). Le 11 nuove classi totalizzano esattamente **61 test** (46 `:core-assistant` + 15 `:app`). |
| **APK + firma (`apksigner` 36.1.0)** | **OK** | `app-debug.apk`: 122.652.604 byte, SHA-256 `767c8232ea151190de571e2f5d4c7e784d4a0467a8bf614c2e8d7536cc5c6ffc`, `Verifies` (v3, `CN=Pampa, O=PampaStore, C=IT`, cert `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`). `app-prova.apk`: 17.902.864 byte, SHA-256 `704209fe23720cf2b90c4bca94a10274d38420adcab53d9f9de5764ee6beb9a0`, `Verifies` (stesso certificato). |
| **Manifest fusi (`debug`, `prova`, `release`)** | **OK** | In tutte e 3 le varianti: `<provider android:name="dev.pampa.pampai.assist.PampaiAssistHost" android:exported="true">` senza `android:process` né `permission`/`readPermission`/`writePermission`, autorità `dev.pampa.pampai.debug.ai.assist` (`debug`/`prova`) e `dev.pampa.pampai.ai.assist` (`release`), `ASSIST_HOST = 3`; `<activity android:name="dev.pampa.pampai.assist.AssistGateActivity">` esportata, `launchMode` assente (standard), `excludeFromRecents`, `noHistory`, `Theme.PampAI.Transparent`, entrambi gli intent-filter (`ASSIST_CONSENT`, `OPEN_ASSIST_CHAT`, categoria `DEFAULT`). |
| **R8 / ProGuard (`prova`, `isMinifyEnabled = true`)** | **OK** | Verifica diretta su `D:\pampai-build\f12-4a1\app\outputs\mapping\prova\{configuration.txt,seeds.txt,mapping.txt,usage.txt}`: mantenuti `PampaiAssistHost`, `AssistGateActivity`, `AssistHostEntryPoint`, `PampaiAssistHosting`, `AssistExecutor`, `AssistHistoryStore`, `AssistHistoryStore$ReceiptRow` + `$$serializer` (`serialize`/`deserialize`) + `Companion`, `AssistHistoryEntity`, `AssistHistoryDao_Impl`, `PampaiDatabase_AutoMigration_8_9_Impl` (fusa da R8 in `4_5_Impl` con le 3 SQL intatte), `TracedTool`, `AiAssistHost`, `AiAssistToolRules`. |
| **Schemi Room `7.json`, `8.json`, `9.json`** | **OK** | `git diff 262c310..ae4d88c` su `7.json` e `8.json` vuoto (byte-identici: `7.json` `fd42b0cb...`, `8.json` `75cc0f4e...`). `9.json` (`937c48fc...`, 60.069 byte): 25 tabelle (+`assist_history` con tutti i 15 campi di `AiAssistHistoryEntry`, PK `requestId`, indici `index_assist_history_app` e `index_assist_history_atMillis`). |
| **Engine (`engine/`, `engine.properties`)** | **OK** | `git diff 262c310..ae4d88c -- engine engine.properties` vuoto; `git -C engine status --porcelain` vuoto; sottomodulo fermo su `31ca700a22961fd754039b8b94b7e4f98695a6f6`. |
| **Commit fuori perimetro (`67fef6f`, `f9718dd`) e `695aa65`** | **OK** | `67fef6f` (`DualSttEngine.kt:351` `sttModel.orEmpty()`): necessario per compilare con R34 (`ReadyProvider.sttModel` nullable), isolato e onesto. `f9718dd` (`FreeOnlyTest.kt:422-427`): preserva la guardia sul caso peggiore R32 aggiungendo l'asserzione sul parser corretto di R34 (non indebolisce il test). `695aa65` (`MemoryF3RedTest.kt:29` `>= 8`): coerente col passaggio a schema 9 (`MigrationsTest` verifica l'uguaglianza esatta a 9). |
