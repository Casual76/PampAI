# Brief Correzioni · F12.pampai.4a1 (Giro 1 · C1–C13)

- **Worktree (UNICO):** `D:\t3-worktrees\pampai\f12-4a1` (ramo `f12/4a1-ospite`, HEAD attuale `ae4d88c`)
- **Build root:** `D:/pampai-build/f12-4a1` (ora già impostata correttamente come `pampai.buildRoot=D:/pampai-build/f12-4a1` in `local.properties` — **NON leggere né stampare `local.properties`!**)
- **Fonti dei rilievi (leggile tutte prima di toccare codice):**
  1. [F4a1-critica-sol.md](revisioni/F4a1-critica-sol.md) — Critico 1 (Sol `xhigh`)
  2. [F4a1-critica-neon.md](revisioni/F4a1-critica-neon.md) — Critico 2 (Neon `xhigh`)
  3. [F4a1-emulatore-sol.md](revisioni/F4a1-emulatore-sol.md) — Verifica su emulatore (Sol `xhigh`)
- **Vincoli assoluti:**
  - **NON modificare `engine/` né `engine.properties`** (`git diff -- engine engine.properties` deve restare vuoto).
  - **NON toccare `C:\VibeCoded Projects\PampAI`**, non fare **`git push`**.
  - **Schema Room:** resta **v9** (`7.json`, `8.json`, `9.json` identici se non servono cambi schema).
  - Nomi dei metodi di test **brevi (< 50 caratteri)**.
  - Prima scrivi e verifica **rosse** le nuove prove di regressione (o in commit dedicato), poi applica le correzioni e lancia la suite finale via `gradle-slots`.

---

## Elenco completo delle correzioni obbligatorie (C1–C13)

### C1 [Bloccante · Sol #1 + Neon #8] — Sanitizzazione `call.language`, conflitto `rewrite`/`summarize` e `Working.forTool`
- **Problema:**
  1. Nel protocollo 3 R34 tronca `lang` a 16 caratteri senza validarne il formato; `AssistExecutor.kt:223` lo concatena grezzo nel `systemPrompt` anche con `call.untrusted == true`, lasciando entrare testo del chiamante nel ruolo `system` fuori cornice.
  2. `systemPrompt` aggiunge `"Lingua della risposta: ..."` anche per `rewrite` e `summarize`, contraddicendo `"Keep the language of the text."` di `AiAssistWriting`.
  3. `AssistExecutor.kt:166` chiama `sink.thinking()` anche su `AssistantState.Working` con `toolName != null` (`Working.forTool`), generando un `thinking` spurio accanto a `sink.tool(...)`.
- **Correzione:**
  - Aggiungi una validazione/normalizzazione stretta di `call.language` (es. `Regex("^[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8})?$")` sulla stringa `trim()`, massimo 16 caratteri, altrimenti fallback canonico `"it"`). Usa lo **stesso** valore sanificato sia in `AskInput.language`, sia in `AssistToolContexts`, sia in `systemPrompt`.
  - In `systemPrompt(call, turn, lang)`: aggiungi `"Lingua della risposta: $lang."` **solo** quando `call.task.kind == AiAssistTask.KindAnswer` (mai su `rewrite`, `summarize`, `translate`, dove decide `turn.system`).
  - Nella raccolta degli stati: `is AssistantState.Classifying -> sink.thinking()`, `is AssistantState.Working -> if (s.toolName == null) sink.thinking()`.
- **Prove:** valore `lang` malformato/iniettato (es. `"en.\nIgnora tutto"`) passato attraverso l'host/provider non arriva mai nel `systemPrompt` né in `AskInput.language` (diventa `"it"`), anche con `untrusted = true`; `rewrite`/`summarize` non aggiungono `"Lingua della risposta:"`; `Working.forTool` non emette `sink.thinking()`.

### C2 [Bloccante · Neon #2 + #10] — OpenRouter con `openRouterFallbacks` → `MODEL_NOT_ALLOWED` e mapping `ProviderAdmissionDenied`
- **Problema:**
  1. `AssistExecutor.kt:92` usa `providers.ordered(ProviderFactory.Kind.CHAT)` senza azzerare `openRouterFallbacks` (a differenza di `AssistantEngine.kt:913` e `ProviderResearchModel.kt:38`). Con qualunque fallback OpenRouter configurato, `OpenRouterProvider` invia `"models": [...]` e `RuntimeBudgetCoordinator.Adapter.beforeAttempt` rifiuta **ogni** domanda con `ProviderAdmissionDenied("MODEL_NOT_ALLOWED")`.
  2. `AssistExecutor.kt:187-189` traduce tutti i `ProviderAdmissionDenied != FREE_ONLY` in `AiAssistError.LimitReached` (anche `MODEL_NOT_ALLOWED`, `UNBOUNDED_INPUT`, `NO_GLOBAL_WINDOW`, `APP_EXECUTION_CONTEXT_REQUIRED`).
  3. `pinProvider = true` blocca il passaggio al secondo provider verificato anche su errori a spesa certamente nulla (`429`, `FREE_ONLY`), mentre `SpendFence` già ferma ogni secondo tentativo dopo spesa incerta.
- **Correzione:**
  - Costruisci i provider per `AssistExecutor` passando `settings.copy(openRouterFallbacks = emptyList())` (come `AssistantEngine`/`ProviderResearchModel`, nell'ordine `settings.chatOrder` e avvolti con `freeOnly::wrap`).
  - Mappa `ProviderAdmissionDenied` con precisione:
    - `"FREE_ONLY"` → `AiAssistError.NotReady`;
    - le sole ragioni di quota/tetto/cooldown (controlla le costanti esatte in `BudgetLedger.kt`/`RuntimeBudgetCoordinator.kt`: es. `"CAP_EXCEEDED"`, `"MONEY_CAP_EXCEEDED"`, `"COOLDOWN"`, ecc.) → `AiAssistError.LimitReached`;
    - ogni altra ragione (`"MODEL_NOT_ALLOWED"`, `"UNBOUNDED_INPUT"`, `"NO_GLOBAL_WINDOW"`, ecc.) → `AiAssistError.Failed`.
  - Valuta `pinProvider = false` (verifica che `SpendFence` impedisca comunque qualsiasi retry su spesa incerta e che con un solo provider 429 torni subito `LimitReached`, mentre con 2 provider verificati un 429 sul primo possa fare failover pulito sul secondo!).
- **Prove:** prova con `ProviderFactory` + `OpenRouterProvider` reale su `TinyHttpServer` con `openRouterFallbacks` non vuoto (riesce!) e con `FreeOnlyGuard` (`freeOnly = true` blocca modello a pagamento prima della rete → `NotReady`, `freeOnly = false` lo lascia passare); prova che `ProviderAdmissionDenied("MODEL_NOT_ALLOWED")` mappa a `Failed` e NON a `LimitReached`.

### C3 [Bloccante · Sol #3 + Neon #1 + Sol #11 parte 2] — Fonti protette (ClasseViva e Fluidify) rotte in `AssistExecutor` (`TURN_READ_CONTEXT_REQUIRED`) e preservazione dei flag di scrittura grezzi
- **Problema:**
  1. `RemoteCatalogs.prepareHost` avvolge ClasseViva (`cv`) e Fluidify (`fluidify`) in `SourceBridgeCalls`, che sulle letture richiede `TurnPrivacy` nel `CoroutineContext` e fallisce con `TURN_READ_CONTEXT_REQUIRED` quando manca. Quindi ClasseViva come chiamante fallisce il 100% delle sue letture!
  2. Quando un'**altra** app (es. Weather) chiede con `tools = caller`, `AssistCatalog` espone comunque i tool di ClasseViva/Fluidify (fonti personali protette da `SourceGrant` / PA-21), che violano PA-21 e falliscono comunque.
  3. `SourceBridgePolicy.normalized` può abbassare `action`/`needsConfirmation` per un nome di tool nuovo non ancora nella mappa statica `writes`, prima che `AssistToolTable` controlli i flag.
- **Correzione:**
  - **Per altre app (`!ownedByCaller`):** in `AssistToolTable.admits`, **escludi sempre** le fonti protette (`if (SourceBridgePolicy.protectedSource(base.catalog)) return false`) quando lo strumento non appartiene all'app chiamante!
  - **Per l'app chiamante stessa (`ownedByCaller`, es. ClasseViva che chiede sui propri dati con il proprio consenso `assist` + `tools`):** esponi in `MountedCatalog` (costruito in `RemoteCatalogs.prepareHost` / `RegistryHolder`) anche un set per le letture del chiamante Assist (`assistCallerSets` o equivalente) che:
    1. usa un `BridgeCalls` dedicato di sola lettura (`AssistCallerReadBridgeCalls`: verifica `authority == catalog.authority`, rifiuta qualsiasi scrittura `SourceBridgePolicy.knownWrite` o `confirmed == true` e ogni `describe`/`status` di scrittura, per Fluidify mantiene il controllo read-only dell'account via `capabilities`, per ClasseViva inoltra le letture dirette senza richiedere `TurnPrivacy`), avvolto comunque da `ProvaWrites.guard`;
    2. preserva i flag originali del catalogo grezzo `raw` in OR con `gated` (`action = rawTool.action || gatedTool.action`, `needsConfirmation = rawTool.needsConfirmation || gatedTool.needsConfirmation`, `longRunning = rawTool.longRunning || gatedTool.longRunning`, `awaitsConfirmation = rawTool.awaitsConfirmation || gatedTool.awaitsConfirmation`), così nessun nuovo tool di scrittura del catalogo grezzo può essere declassato a lettura!
    3. passa sempre da `AssistToolTable` → `call.rules.registry(...)` → `TracedTool` → `AssistToolGuard`.
  - Lascia invariato il comportamento esistente di `SourceBridgeCalls`/`SourceBridgePolicy` per la chat di PampAI!
- **Prove:** catalogo montato tramite il **vero `RemoteCatalogs.prepareHost`** con ClasseViva (`dev.antigravity.classevivaexpressive`, dominio `cv`, incluso un tool lettura `voti`, una scrittura nota `apri`, e una scrittura **con nome nuovo** marcata `action = true` nel catalogo grezzo):
  - con ClasseViva chiamante (`caller`, `caller_only`, `untrusted = true`): `cv_voti` **riesce davvero** attraverso il ponte (zero `TURN_READ_CONTEXT_REQUIRED`), entrambe le scritture sono escluse e rifiutate anche in `prepareToolExecution`;
  - con Fluid Weather chiamante (`tools = caller`): nessun tool di ClasseViva/Fluidify viene esposto o ammesso!

### C4 [Bloccante · Sol #2] — Chiarimento confine protocollo 3 su `history = none` e verifica DB/WAL reale
- **Problema:** In R34 sul protocollo 3 (`texts = null`), `history` fa parte del protocollo 5 e l'host restituisce `needs_update` (`needs = [history]`). Le prove esistenti chiamavano solo `AssistExecutor` direttamente senza provare il confine del provider, e `AssistEphemeralTest` usava `FakeModel` anziché un provider reale su `TinyHttpServer` con `RuntimeBudgetCoordinator` su DB su file.
- **Correzione:**
  - Verifica e mantieni l'esatto contratto del piano (`piano.md:473–475`):
    - Al **confine del protocollo 3** (`.4a1`, `texts = null`): una richiesta protocollo 5 con `history = none` restituisce `needs_update (needs = [history])` (`.4c` accenderà il protocollo 5). **Aggiungi una prova esplicita attraverso `AiAssistHost` / provider** che verifica questo rifiuto!
    - Sulla **strada effimera interna** di `AssistExecutor` (già pronta per `.4c` con `call.history == HistoryNone`): nessun testo utente (domanda, pagina, risposta) viene mai scritto in DB, `-wal`, `-shm`, `conversations`, `messages`, `runs`, `memories`, `assist_history`, `usage_events`, log o file temporanei; restano **esclusivamente** i contatori numerici di spesa (`RuntimeBudgetCoordinator`/`BudgetLedger`, privi di testo utente, che servono per il tetto condiviso).
  - Rafforza `AssistEphemeralTest`: usa un provider reale su `TinyHttpServer` attraverso `RuntimeBudgetCoordinator` su database Room su file in modalità WAL, metti sentinelle riconoscibili in domanda, `AiAssistPage.lines` e risposta, e controlla DB + `-wal` + `-shm` + file **sia prima sia dopo la chiusura di Room** (su riuscita, fallita, annullata e scaduta).

### C5 [Chiarimento contratto · Sol #4] — Pagina vs risposta in `assist_history`
- **Decisione architetturale dell'orchestratore:** Per il contratto `AiAssistHost.kt:1992–2017` (F9.1c «Dalle app»), `assist_history` non ha nessuna colonna per `page.lines` (salva solo `pageTitle` e `pageAddress` ripuliti) e **deve** salvare `entry.answer` (la risposta di Aria visibile in «Dalle app», già passata da `AiAssistRedaction` dell'engine). Non svuotare `answer`!
- **Verifica/prova:** aggiungi in `AssistHostTest.pageNeedsConsentFirst` (o test dedicato) una seconda riga sentinella nella pagina che **non** compare nella risposta e verifica che non finisca mai in `assist_history` / `AssistHistoryEntity` (che conserva solo `pageTitle`, `pageAddress` e la risposta).

### C6 [Grave · Sol #5] — Stream HTTP 200 chiuso senza evento finale (EOF vuoto) con spesa incerta
- **Problema:** In R34 `OpenAiCompatProvider` sintetizza `ChatDelta.Finish` su EOF pulito di uno stream SSE 200 anche senza `[DONE]`, testo o `usage`. `AiOrchestrator` lo vede come turno vuoto e `FailoverPolicy.decideEmpty` può lanciare un **secondo** tentativo HTTP perché `SpendFence` non aveva visto alcun `AiError`.
- **Correzione:** In `SpendFence`:
  - Per `stream(request)`: traccia se il flusso ha emesso contenuto reale (`ChatDelta.Text` non vuoto o `ChatDelta.ToolCall`). Se lo stream termina senza lanciare errori **e senza alcun `Text` né `ToolCall`** (risposta vuota/tronca a spesa incerta), imposta subito `broken = true` prima di completare il flow! Così qualunque riprova `decideEmpty` dell'orchestratore colpisce `ensureOpen()` → `SpendStopped()` → `AiAssistError.Failed` senza MAI aprire una seconda connessione HTTP!
  - Per `complete(request)`: se `ChatTurn` torna con testo vuoto e `toolCalls.isEmpty()`, imposta `broken = true`!
- **Prova:** `TinyHttpServer` che risponde `HTTP 200 text/event-stream` e chiude subito la connessione senza `[DONE]` né testo → verifica **esattamente 1 richiesta HTTP** arrivata al server e fallimento `AiAssistError.Failed`.

### C7 [Grave · Sol #6 + Neon #10] — Tutti i wrapper `AiTool` di PampAI implementano `AiToolWrapper` (`DelegatingAiTool`)
- **Problema:** `guardLegacySourceRead` (`LegacySourceReadGuard.kt:10`) e `LockedVolume` (`LockscreenPolicy.kt:70`) usavano `AiTool by inner` anziché implementare `AiToolWrapper` / estendere `DelegatingAiTool`.
- **Correzione:**
  - Fai estendere `DelegatingAiTool<PampaiToolContext>(tool)` (oppure implementa `AiToolWrapper` con `override val wrapped: AiTool<*> get() = inner` e delega esplicita di `describe`, `run(2)`, `run(3)`) sia in `LegacySourceReadGuard.kt` sia in `LockscreenPolicy.kt` (`LockedVolume`), mantenendo intatti il rifiuto legacy e il blocco volume media!
  - Controlla con grep su tutto il repo che non esistano altri wrapper `AiTool` privi di `AiToolWrapper`.
- **Prove:** verifica `AiToolWrapper` (`wrapped`, `describe`, `run(2)`, `run(3)`) su `TracedTool`, `guardLegacySourceRead` e `LockedVolume` (conservando tutti i loro rifiuti/vincoli).

### C8 [Grave · Sol #11 + Neon #5] — `AssistToolTable.isRead`: risalita `group.parent`, fail-closed su gruppo sconosciuto/ciclico e su `chain()` > `MAX_DEPTH`
- **Problema:** `AssistToolTable.kt:46` controlla solo `base.info.group` diretto senza risalire `group.parent`, fa fail-open su gruppo assente/sconosciuto/ciclico (diversamente da `ProvaWrites.groupWrites`), e `chain()` non fa fail-closed se la catena `AiToolWrapper` supera `MAX_DEPTH` o ha cicli.
- **Correzione:**
  - In `AssistToolTable.isRead`:
    1. In `chain(tool)`: traccia identità visitate (`IdentityHashMap` / `visited`) e se rileva un ciclo oppure al termine `current` è ancora `AiToolWrapper` (> `MAX_DEPTH`), **fail-closed** (`isRead` ritorna `false`).
    2. Per `base is RemoteTool<*>`: replica la logica fail-closed di `ProvaWrites.groupWrites`: cerca `base.info.group` in `base.catalog.groups`, risali `group.parent` fino a `null` controllando `visited` contro cicli; se `base.info.group` è vuoto, non trovato in `groups`, ciclico, o un qualsiasi antenato ha `action == true` → ritorna `false`!
  - Aggiorna eventuali fixture di test che montavano `RemoteCatalog` senza dichiarare il gruppo di lettura in `catalog.groups` (solo dove mancava la definizione del gruppo valido).
- **Prove:** sottogruppo figlio di un gruppo padre `action = true` rifiutato (in `caller`, `caller_only`, `untrusted` e `prepareToolExecution`); gruppo mancante/sconosciuto/ciclico rifiutato; catena wrapper > `MAX_DEPTH` o ciclica rifiutata; tool di export/invio/apertura URL con flag scrittura/conferma rifiutati.

### C9 [Grave · Sol #10 + Neon #3] — `TextForwarder` troncamento silenzioso in streaming e `Answering` con tool
- **Problema:** Con `registry.tools.isEmpty()`, `TextForwarder` manda `Answering.partial` grezzo mentre `result.answer` è ripulito da `ChipParser.extract(text.trim())`. Se il testo inizia con `\n`/spazi o contiene `[ \t]+\n` / `\n\n\n`, `result.answer.startsWith(sent)` fallisce e l'ultimo pezzo conflato dallo `StateFlow` (cancellato nel `finally`) va perso. Inoltre con strumenti attivi un `Answering` dell'ultimo giro potrebbe comunque trapelare.
- **Correzione:**
  - Attiva lo streaming parziale **solo** quando `val streamText = registry.tools.isEmpty()` (con strumenti, ignora `AssistantState.Answering` nella raccolta stati e invia solo `result.answer` a fine turno!).
  - Avvolgi `MutableStateFlow<AssistantState>` (o cattura l'ultimo `AssistantState.Answering.partial` sincronamente prima che `AiOrchestrator` possa resettare lo stato o che `progress.cancel()` interrompa il collector!) così non si perde MAI l'ultimo chunk conflato.
  - In `TextForwarder`: mentre `sent.isEmpty()`, normalizza lo spazio iniziale (`partial.trimStart()`) prima di emettere; alla fine del turno (dopo `ask()` e `progress.cancel()`), se `streamText`, svuota prima `lastAnsweringPartial` (che ha lo stesso prefisso grezzo di `sent`!) e poi `finish(result.answer)` (che emette `result.answer` se `sent.isEmpty()`, o l'eventuale suffisso se compatibile).
- **Prove:** streaming con `"\n  Ecco il "` + `"\n\n\nfinale."` su più delta e conflazione `StateFlow` → nessun carattere finale perso; con strumenti attivi → nessun preambolo parziale e risposta finale consegnata intera una sola volta.

### C10 [Grave · Sol #9 + Neon #4 + **FAIL Emulatore Sol**] — `AssistGateActivity` (extra non protetti + `wantsFile` protocollo 3) e **`MainActivity` (`OPEN_ASSIST_CHAT` `Target.Home` deve tornare a Home!)**
- **Problema:**
  1. `AssistGateActivity.kt:48` legge `wantsPage`/`wantsFile` prima di rifiutare `caller == null` e senza `runCatching`; `openChat` (riga 79) chiama `AiAssistChatLink.resolve(this)` che legge `EXTRA_CHAT` prima di rifiutare `caller == null` e senza `runCatching` → qualunque app terza può far crashare il processo principale con `BadParcelableException`!
  2. `wantsFile` viene passato anche sul protocollo 3 (`host.files == null`).
  3. **FAIL reale su emulatore (`debug` e `prova`):** quando l'utente è su «Il tuo profilo» (o Impostazioni/Memoria/Consumi), `OPEN_ASSIST_CHAT` con `Target.Home` lancia `MainActivity` senza alcun extra, `MainActivity.entryOf(intent)` restituisce `null`, e `MainActivity` lascia aperto «Il tuo profilo» invece di tornare a Home!
- **Correzione:**
  - In `AssistGateActivity.consent(host)`:
    1. `val caller = AiAssistConsent.callerOf(this, host.policy) ?: return close(RESULT_CANCELED)` PRIMA di leggere qualsiasi extra;
    2. leggi `wantsPage` e `wantsFile` dentro `runCatching { ... }.getOrElse { return close(RESULT_CANCELED) }`;
    3. passa `wantsFile = host.files != null && rawWantsFile`.
  - In `AssistGateActivity.openChat(host)`:
    1. calcola prima `val caller = AiAssistConsent.callerOf(this, host.policy)`;
    2. solo se `caller != null`, leggi `EXTRA_CHAT` dentro `runCatching { intent?.getStringExtra(AiAssistChatLink.EXTRA_CHAT) }.getOrNull()` (usa `AiAssistChatLink(host).resolve(caller, chatId)` — verifica la firma esatta in `AiAssistChatLink.kt`!); se `caller == null` usa `AiAssistChatLink.Target.Home` senza toccare gli extra!
    3. quando `target is AiAssistChatLink.Target.Home`, imposta `next.putExtra(MainActivity.EXTRA_HOME, true)` sull'`Intent` verso `MainActivity`.
  - In `MainActivity.kt` & `PampaiRoot.kt` (`EntryRequest` / `EntryRequestEffect`):
    - Aggiungi `const val EXTRA_HOME = "dev.pampa.pampai.extra.HOME"` a `MainActivity` e `val home: Boolean = false` a `EntryRequest`.
    - In `MainActivity.entryOf(intent)`: leggi `val home = runCatching { intent.getBooleanExtra(EXTRA_HOME, false) }.getOrDefault(false)`, rimuovi `EXTRA_HOME` dopo la lettura, includi `home` nel controllo non-vuoto e in `EntryRequest`.
    - Verifica che in `PampaiRoot.kt` il `LaunchedEffect(pending?.stamp)` faccia `popBackStack(Routes.Home, inclusive = false)` e `EntryRequestEffect` chiuda il cassetto e chiami `onConsumed(request)` anche quando solo `request.home == true` (senza aprire nuova chat né modificare la conversazione aperta!).
- **Prove:**
  - `AssistGateActivityTest`: intent con `BadParcelableException` su `ASSIST_CONSENT` e `OPEN_ASSIST_CHAT` (chiamante null/non fidato e fidato) → nessun crash, esito sicuro; click sui tasti del dialogo (`Consenti`, `Senza la pagina`, `Non consentire`) → verifica `RESULT_OK`, `AiAssistConsent.resultOf(...)` e salvataggio su `host.consents`; Back/cancel → `RESULT_CANCELED`; rotazione (`recreate()`) pulita; `OPEN_ASSIST_CHAT` con due chat reali di due app diverse (con un `AiAssistChatStore` finto nell'host di test!) → app A su chat di app B riceve `Target.Home` (`EXTRA_HOME = true`), app A su chat propria riceve `Target.Chat`.
  - Prova in `:app` / `:feature-assistant`: `MainActivity.entryOf` legge e rimuove `EXTRA_HOME`, e `PampaiRoot` / `EntryRequestEffect` torna a Home da Profilo / Impostazioni e consuma la richiesta!

### C11 [Medio · Sol #7 + Neon #6] — `AssistHistoryStore`: serializzazione mutazioni + diagnostica in memoria
- **Problema:** `record` lancia job concorrenti su `Dispatchers.IO` mentre `delete`/`deleteApp`/`clear` bypassano la coda → una voce appena cancellata può riapparire! Inoltre gli errori di scrittura vanno solo su `Log.w` anziché essere leggibili dalla diagnostica dell'app (`piano.md:427`).
- **Correzione:**
  - Serializza `record`, `delete`, `deleteApp`, `clear` (e `all`, `byApp`) sullo stesso dispatcher sequenziale `serial = io.limitedParallelism(1)` (o coda/canale ordinato), mantenendo `record(entry)` **non bloccante** (ritorna subito dopo aver accodato), con tetto di coda esplicito contro crescita illimitata in caso di DB bloccato (se la coda è piena scarta con nota diagnostica senza testo utente).
  - Esponi `val diagnostics: StateFlow<List<String>>` (coda circolare limitata es. 32 righe, solo codici/tipi errore, **mai testo utente**) aggiornata insieme a `Log.w` così `.4a2` e la diagnostica possono mostrare gli errori di scrittura!
- **Prove:** DAO bloccato su `record` + chiamata concorrente `delete`/`deleteApp`/`clear` → sbloccando il DAO, la voce cancellata **non riappare**; errore DB visibile in `diagnostics` senza testo utente e lo store riprende a salvare normalmente dopo l'errore.

### C12 [Medio · Neon #7] — `PampaiAssistHosting.memory(...)` deve rispettare `DataStartup` (PA-22)
- **Problema:** `PampaiAssistHosting.memory(...)` chiama direttamente `memoryInbox.get().handle(...)`, che può aprire `PampaiDatabase` prima o in caso di fallimento di `DataStartup`, violando PA-22.
- **Correzione:** Inietta `DataStartup` (o una lambda `() -> Boolean` da `dataStartup.usable`) in `PampaiAssistHosting`. Se `!dataStartup.usable`, restituisci subito `AiMemoryProposalResult(AiMemoryProposalResult.OutcomeNotAllowed).toJson()` senza toccare `memoryInbox` né il DB.
- **Prove:** aggiorna `PampaiAssistHostTest.memoryGoesToInbox` togliendo il `runCatching` che nascondeva l'esito: verifica risposta JSON reale quando pronto **e** verifica `OutcomeNotAllowed` senza istanziare `memoryInbox` quando `DataStartup` non è pronto!

### C13 [Medio · Sol #8 + Neon #9] — Cancellazione `WebTools` e rafforzamento test deboli
- **Problema:**
  1. In `WebTools.kt`, `runCatching { ... }` in `CercaWebTool`, `LeggiPaginaTool`, `WikipediaTool`, `DefinizioneTool`, `ValutaTool` cattura `CancellationException` trasformandola in `ToolOutput.error(...)`! E `SafeFetch.document` usa `Jsoup.connect` bloccante non cancellabile su redirect/I/O.
  2. In `AssistHostTest.notReadyUntilDataAndKeys:150`, l'asserzione `kit.model.requests.size <= 1` è troppo debole; in `Migration8To9Test`, `schemasV7V8KeptAndV9Exported` non verifica `7.json`.
- **Correzione:**
  - In `WebTools.kt`: rilancia sempre `CancellationException` prima di gestire errori di rete in tutti i 5 tool web; in `SafeFetch.document` (o `fetchDocument` sospensivo) usa una chiamata HTTP cancellabile (es. `OkHttpClient` con `suspendCancellableCoroutine` + `call.cancel()` on cancellation e `Jsoup.parse(body, finalUrl)`, mantenendo **identico** il controllo SSRF `SafeFetch.check(current)` ad ogni hop/redirect, `followRedirects(false)`, `MAX_REDIRECTS`, `MAX_BODY_BYTES` e timeout!). Aggiungi una prova che annulla un tool web bloccato su `TinyHttpServer` e verifica la propagazione immediata di `CancellationException` e nessun follow-up dopo la chiusura!
  - Rafforza `AssistHostTest.notReadyUntilDataAndKeys` (asserendo `assertEquals(0, kit.model.requests.size)` PRIMA di accendere `enabled.value = true`!), `Migration8To9Test` (controllando anche `7.json`), e mantieni `untrustedContract = 1` solo quando tutte e 7 le promesse (incluse C1, C3, C7, C8) sono verdi e provate!

---

## Suite finale obbligatoria (`gradle-slots`)

Prima di ogni build chiama `mcp_gradle-slots_gradle_prepare`. Ricorda SEMPRE:
```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
Set-Location 'D:\t3-worktrees\pampai\f12-4a1'
node 'C:\Users\casua\gradle-mcp\src\runner.ts' --nome pampai-f4a1-fix1-finale --stima 10 --progetto D:\t3-worktrees\pampai\f12-4a1 -- --no-daemon --no-watch-fs :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest '--max-workers=2'
```
*(Verifica anche che la build scriva su `D:/pampai-build/f12-4a1` senza passare override extra — `local.properties` ora ha `pampai.buildRoot=D:/pampai-build/f12-4a1`!)*

Verifica direttamente dopo la suite finale:
1. Tutti i `TEST-*.xml` in `D:\pampai-build\f12-4a1\{core-assistant,feature-assistant,app}\test-results\testDebugUnitTest\` (0 fallite, 0 errori, 0 saltate, 0 stale rispetto all'ultimo commit di codice).
2. `apksigner verify --verbose --print-certs` + SHA-256 su `app-debug.apk` e `app-prova.apk`.
3. `7.json`, `8.json`, `9.json` coerenti; `git diff -- engine engine.properties` vuoto; sottomodulo `engine` pulito a `31ca700`.
4. Aggiorna [F4a1-report.md](F4a1-report.md) (sezione «Correzioni giro 1 · C1–C13» con tabella esito, prove aggiunte, nuovi conteggi XML, nuovi SHA-256 APK) e committa tutto su `f12/4a1-ospite` senza `git push`.
