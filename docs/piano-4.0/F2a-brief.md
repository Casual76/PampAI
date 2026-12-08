# Brief · F12.pampai.2a — L'IA che lavora meglio: contesto in coda, conversazione intera, prompt nuovo, ricerca strumenti, PA-12 e contatore

- **Ramo / worktree:** `f12/2a-contesto-storia-prompt` (da `main` @ `d3b0278`, Engine **R35** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`).
- **Base di piano:** `docs/piano-4.0/piano.md` (§ 5 `F12.pampai.2a`, § 3 tabella `AskInput`/`AiOrchestratorConfig`, `PA-02`, `PA-03`, `PA-09` / D4 = B, `PA-12`, `P-09`).
- **Ambiente di sviluppo e test:** **Cloud VM** (`/home/builder/worktrees/pampai-f12-2a`, da `origin/f12/2a-contesto-storia-prompt`, `engine/` inizializzato a `5616b73c` con `--reference /home/builder/projects/fluid-engine`).
- **Vincoli immutabili:**
  - NON modificare `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, né alcuno degli schemi Room esistenti `7.json`..`13.json`.
  - NON leggere, stampare né loggare `local.properties` o segreti.
  - Ogni nuovo metodo `@Test` deve avere nome `< 50` caratteri (vincolo Windows path/XML).
  - Gradle SEMPRE via `gradle-slots` (`gradle_prepare`), `--max-workers=2`, `--rerun` dopo ogni task di test.

---

## 1. Prompt di sistema fermo (`< 1.300` gettoni) e contesto dinamico in `AskInput.turnContext`

### 1.1 Prompt di sistema (`core-assistant/.../prompt/PromptBuilder.kt`)
- Ripartire dalla bozza corta di F9.2 (`engine/engine-ai/src/test/resources/f9-2/prompt-sistema-breve.txt`, ~1.080 gettoni) adattata a PampAI 4.0:
  - **Senza `modello_avanzato`** (`offerDeepTool = false`).
  - **Senza le due regole in contraddizione** (vecchio `PromptBuilder.kt:54` contro `:59/:64`): spiegare, scrivere, tradurre, codice e ragionamento li fa Aria senza strumenti; gli strumenti servono per dati del telefono, delle app collegate e del web di oggi.
  - **Senza parole urlate in maiuscolo** (`OGNI`, `NON`, `SOLO`, `DATO`, `BLOCCATO` → prosa naturale).
  - **Strumenti e ricerca:** nominare `apri_categoria` (e `apri_sottocategoria`) per le aree di PampAI e `cerca_strumenti` per le altre app e i connettori.
  - **Regole chiave:**
    - I conti (somme, medie, conversioni, differenze fra date, valute) li fanno gli strumenti di calcolo.
    - **Risultati tagliati:** quando uno strumento restituisce un risultato troncato, dirlo e restringere la ricerca invece di inventare il resto.
    - **Fonti:** citare fonti/URL reali solo da ciò che gli strumenti o l'utente hanno fornito, senza inventare link, nomi o numeri.
    - **2–3 esempi brevissimi** concreti (es. domanda di conoscenza/ragionamento senza strumenti; uso multi-passaggio con `cerca_strumenti`; data naturale in italiano senza cambiare giorno).
    - **Una riga sintetica per ogni app collegata raggiungibile coi verbi del mestiere** (solo quando `!lockscreen`! Serve anche per `.18`; da bloccato NESSUN nome di app collegata entra mai né nel prompt di sistema né in `turnContext`).
    - Modalità testo vs voce (`AskMode.TEXT` / `AskMode.VOICE`) e stato azioni/superficie restano chiari e concisi.
  - **Tetto obbligatorio:** il prompt di sistema (con aree di casa + elenco app raggiungibili tipiche) deve stare **sotto i 1.300 gettoni** (`HistoryCompactor.estimateTokens(systemPrompt) < 1_300`), verificato da test automatico.

### 1.2 Contesto dinamico in `AskInput.turnContext` (`PromptBuilder.kt`, `AssistantEngine.kt`)
- Separare nettamente:
  - `PromptBuilder.buildSystem(p: PromptContext)` (o `PromptBuilder.build(p)` → `BuiltPrompt(system, turnContext)` mantenendo chiarezza nei chiamanti): **il prompt di sistema NON deve dipendere** da ora/giorno (`nowLabel`), schermo (`screenNote`), allegati (`attachmentsNote`), ricordi (`memoryBlock`), categorie/strumenti aperti (`loadedCategories`/`loadedTools`), titolo conversazione (`conversationTitle`), plugin (`pluginLabel`), stato temporanea (`temporary`) o avviso schermo bloccato (`lockscreen` — fatto salvo che `connectedApps` su `catalog.lockscreen` non contiene mai app collegate!).
  - `PromptBuilder.buildTurnContext(p: PromptContext)` → passato in **`AskInput.turnContext`**:
    - `Adesso: ${p.nowLabel}` (data + giorno della settimana + ora + fuso)
    - `Schermo: ...` (se presente)
    - `Allegati: ...` (se presente)
    - `Categorie/strumenti aperti: ...` (se presenti)
    - `Conversazione: ...` (se `autoTitled`)
    - `Plugin: ...` (se scelto)
    - Nota `chat temporanea` (se `temporary`)
    - Nota `telefono bloccato` (se `lockscreen`)
    - Blocco ricordi (`memoryBlock`, se non vuoto), **posto in fondo con intestazione/confine deterministico** per consentire la rimozione pulita al termine del turno (vedi § 2.2).
- **Verificare la stabilità di cache:** due turni consecutivi della stessa conversazione (minuto diverso, titolo arrivato dopo il turno 1, nuova categoria aperta, ricordi diversi) devono produrre un `Message.System` **identico byte per byte**.

---

## 2. Conversazione intera (`longHistory`), politica di salvataggio, rami e igiene ricordi (Room v13 → v14)

### 2.1 Schema Room v14 (`PampaiDatabase.kt`, `ConversationsRepository.kt`)
- Alzare `PAMPAI_DB_VERSION = 14`, aggiungere `AutoMigration(from = 13, to = 14)` ed esportare `14.json` (schemi `7.json..13.json` **assolutamente immutati**).
- **Nuove tabelle / colonne additive (evitare bloat su `messages` per proteggere `CursorWindow` durante `observeAll`):**
  1. **`exchange_records`** (`@Entity(tableName = "exchange_records")`, FK `messageId → messages(id) ON DELETE CASCADE`):
     - `@PrimaryKey val messageId: Long` (id del messaggio `ASSISTANT` dello scambio)
     - `val conversationId: Long` (indicizzato)
     - `val messagesJson: String?` — lista JSON dei `Message` dello scambio (`Exchange.messages`), sanitizzata secondo § 2.2
     - `val fence: String?` — sigillo dello scambio (`Exchange.fence`, F8.123d)
  2. **`branch_summaries`** (`@Entity(tableName = "branch_summaries")`, FK `coveredMessageId → messages(id) ON DELETE CASCADE`, FK `conversationId → conversations(id) ON DELETE CASCADE`):
     - `@PrimaryKey val coveredMessageId: Long` (id del messaggio `ASSISTANT` dell'ultimo scambio coperto dal riassunto: poiché in un albero il percorso radice→nodo è univoco, lega il riassunto **esattamente al ramo**!)
     - `val conversationId: Long` (indicizzato)
     - `val text: String`
     - `val exchanges: Int`
     - `val lastAtMillis: Long`
     - `val lastQuestion: String`
     - `val byModel: Boolean`
  3. Su **`conversations`**:
     - `@ColumnInfo(defaultValue = "NULL") val loadedToolsJson: String? = null` (strumenti caricati con `cerca_strumenti` / preload, salvati per conversazione come `loadedGroupsJson`).
- Pulizia esplicita (oltre a `ON DELETE CASCADE`) in `discardVersion`, `delete`, `deleteAll`.

### 2.2 Politica di serializzazione di `Exchange.messages` e igiene ricordi (D4 = B, C3, PA-09)
- **Allegati per riferimento — MAI base64 in Room:**
  - Ogni `ContentPart.Image` / `ContentPart.Document` presente in `Message.User` viene serializzato come riferimento compatto `{ "kind": "attachmentRef", "attachmentId": <id>, "displayName": <nome> }` agganciato alla riga già esistente in `attachments` (per lo stesso messaggio utente).
  - Qualsiasi parte binaria senza riga corrispondente in `attachments` (difesa in profondità) viene ridotta a testo sicuro `AiPrompts.attachmentEarlier("it", part.displayName)` — **mai** bytes né base64 nel DB.
  - **Rilettura da Room (`ConversationsRepository.exchanges`):**
    - Per gli scambi **non ultimi** (`index < lastIndex`): non caricare i byte del file da disco! Decodificare direttamente `attachmentRef` in `ContentPart.Text(AiPrompts.attachmentEarlier("it", displayName))` (identico a ciò che farebbe `HistoryCompactor.replayOf`, così un PDF da 10 MB nel turno 1 non carica mai 10 MB in RAM quando si riapre una chat lunga!).
    - Per l'**ultimo** scambio (`index == lastIndex`): risolvere `attachmentRef` leggendo il file da `attachments.path` (ripiegando su `AiPrompts.attachmentEarlier` se il file non esiste più su disco).
- **Tetto per riga su `messagesJson` (`MAX_EXCHANGE_JSON_BYTES = 131_072`, 128 KiB UTF-8):**
  - Ben sotto il limite Android `CursorWindow` (2 MiB).
  - Non persistere blob `Message.Assistant.raw` sovradimensionati (omettere `raw` se `> 4_096` char o non necessario tra riavvii; mantenere `text` e `toolCalls`).
  - Se il JSON supera 128 KiB, ridurre progressivamente i `Message.ToolResult.content` più lunghi mantenendo domanda/risposta e coppie `toolCalls`/`ToolResult` integre; se resta comunque sopra soglia, salvare `messagesJson = null` (il replay ripiega pulito su `question` + `answer`).
- **Blocco ricordi MAI salvato nella storia né rigiocato nei turni vecchi (PA-09 / D4 = B / C3 — CRITICO!):**
  - Con `historyKeepsTurnContext = true`, `AiOrchestrator.sentTurn()` lascia `turnContext` dentro `Exchange.messages[0]` (`Message.User`).
  - **Subito dopo `orchestrator.askWithRequestPreview(...)`** (PRIMA di salvare in Room **e** PRIMA di tenere `conversation` in `memoryConversations`!), rimuovere la sezione ricordi dal `Message.User` dell'ultimo scambio tramite un helper deterministico `PromptBuilder.stripMemoryFromTurnContext(text)` (che gestisce sia il testo diretto sia il testo incapsulato in `AiPrompts.turnContext`).
  - In questo modo:
    - Nel turno corrente, `turnContext` porta il blocco ricordi calcolato da `resolveSessionMemory` (che applica D4 = B in chat aperta e C3 per revoche/esclusioni).
    - Nei turni successivi della stessa chat aperta, gli scambi passati in `Exchange.messages` NON contengono il vecchio blocco ricordi (quindi una revoca C3 o un'esclusione sparisce immediatamente da tutti i messaggi inviati al provider!).
    - Al riavvio/riapertura della conversazione, in Room non c'è alcun blocco ricordi in `exchange_records` né nei `branch_summaries` (perché il riassuntore legge solo scambi già privati del blocco ricordi!).
    - Se viene eseguito un `forgetAll` o una revoca grant/esclusione con ricordi sourced, assicurarsi che nessun ricordo revocato/tolto riemerga nemmeno dopo riassunto o riapertura (verificare entrambi i casi: **ricordo tolto prima del riassunto** e **ricordo tolto dopo il riassunto**!).
- **Sigillo (`Exchange.fence`):** salvato in `exchange_records.fence` e rimesso su `Exchange.fence` al caricamento da Room.

### 2.3 Rimozione del tetto di 8 scambi, cache `memoryConversations` e coerenza rami
- Rimuovere il tetto fisso `limit = 8` in `AssistantEngine.rebuild` e `ConversationsRepository.replayContext` (mantenere il parametro `limit: Int = Int.MAX_VALUE` su `ConversationsRepository.exchanges` per compatibilità coi test esistenti che passano `8` esplicitamente).
- **Riuso coerente di `memoryConversations`:** mantenere il campo privato `memoryConversations` (usato via reflection da `OrdinaryTurnPrivacyTest`), associando a ogni entry l'ancora di ramo (`branchLeafId: Long?`):
  - In `answer()`: riusare la `Conversation` in RAM quando `branchLeafId == started.historyLeafId` (preservando anche `lastToolNames` per la cache degli schemi di F9.10c/e!), altrimenti ricostruire il ramo esatto da Room (`rebuild`) caricando tutti gli scambi del ramo, i relativi `exchange_records` (`messages` + `fence`), il `branch_summaries` più avanzato tra gli antenati del ramo (se valido secondo `HistoryCompactor.covered`), `loadedGroups` e `loadedTools`.
  - Su `Edit`, `Regenerate`, `selectVersion`, `discardVersion`, turno privato o `TurnPrivacyInvalidated`: garantire isolamento completo dei rami (il riassunto di un ramo non contamina mai un ramo fratello; i turni privati `private`/`research`/`privacy_invalidated` restano sempre esclusi dal replay e dal riassunto).
  - Salvare in Room al commit (`answer()`): `exchange_records` dello scambio appena concluso, `branch_summaries` se `conversation.summary` è stato creato/aggiornato (ancorato al `messageId` dell'assistente di `exchanges[summary.exchanges - 1]`), `loadedGroups` e `loadedTools`.

---

## 3. Ricerca strumenti differita, router di casa, `PreRouter` + `skipRouter`

### 3.1 `RegistryBuilder.kt` e `PampaiCatalog.kt`
- **`PampaiCategory.DISPOSITIVO.hint`**: aggiungere «email» (`...contatti e chiamate, messaggi, email, notifiche...`).
- **App remote differite (`deferred`):** in `RegistryBuilder.build`, passare tutti i gruppi delle app collegate (`sets.flatMap { it.groups }.toSet()`) come `deferred` a `ToolRegistry(..., deferred = deferredGroups, searchTerms = searchTerms)`.
- **`searchTerms` per app remote E gruppi di casa:**
  - Per i gruppi delle app remote: parole del mestiere (`TRADE_WORDS` per `cv`, `meteo`, `bus`, `store`, `convert`, `mail`, `archive`, `notes`, ecc., inclusi termini per gruppo come `meteo_giornaliero` → giorni della settimana/domani/weekend) + `appLabel` + `domain` + `vocabulary`.
  - Per i gruppi di casa (`PampaiGroup.entries`): parole d'uso quotidiano per ciascun gruppo, includendo esplicitamente **`email`, `mail`, `posta`** in `PampaiGroup.CONTATTI` (area `dispositivo`), più sinonimi chiari per `OROLOGIO`, `PROMEMORIA`, `CALENDARIO`, `NOTIFICHE`, `SISTEMA`, `APRI`, `INFO`, `WEB`, `CALCOLO`, `SCHERMO`, `RIPRODUZIONE`, `LIBRERIA`, `ARIA`.
- **Router che vede solo casa (`ariaRouter`):** costruire `AiRouter` con `groups = registry.homeGroups`, `defaultGroups = listOf(PampaiGroup.ARIA).filter { it in registry.homeGroups }`, `categories = registry.categories`.
- **Sommario per il prompt (`MountedCatalog`):**
  - `summary`: le aree di casa (`registry.categories`).
  - `deferredSummary` / `reachableApps`: elenco sintetico delle app differite raggiungibili con `cerca_strumenti` e i loro verbi del mestiere (vuoto su `lockscreen`).
- **`LockscreenPolicy.restrict`:** preserva `searchTerms` filtrati ai soli gruppi ammessi da bloccato, `deferred = emptySet()`.
- **Plugin su app differita (`AssistantEngine.kt`):** cercare `pluginId` su `(registry.categories + registry.deferredCategories)` così un plugin scelto su un'app remota continua a funzionare!

### 3.2 `PreRouter.kt` e `skipRouter` in `AssistantEngine.kt`
- Mantenere `PreRouter` col verdetto chiaro (`confident = true` quando un solo gruppo vince nettamente, aprendo subito anche il gruppo dell'app nominata per `.18` / `piano.md:683`) e verdetto **incerto** (`confident = false` quando 0 gruppi o più gruppi competono).
- **Wiring `skipRouter` in `AssistantEngine.kt`:**
  - Attivare `skipRouter = requestRegistry.searchable` (quando ci sono app differite nel registry, il precaricamento BM25 di `AiOrchestrator` funge da router locale anche per i gruppi di casa senza la chiamata HTTP al router remoto; quando `!requestRegistry.searchable`, ad esempio senza app collegate o nei test con soli tool locali come `MemoryEngineFixTest`/`MemoryR2EngineTest`, il router di casa resta attivo perché `AiOrchestrator.preload` esce subito con `!registry.searchable`).
  - **Attenzione critica sul verdetto incerto con `skipRouter = true`:** in `AiOrchestrator.localInitialGroups`, quando `skipRouter = true`, l'orchestratore apre direttamente tutti i gruppi passati in `routerHint`! Quindi:
    - se `pre.confident && preGroups.isNotEmpty()` → `preselectedGroups = preGroups + pluginGroups`, `routerHint = emptySet()`.
    - se `!pre.confident`:
      - con `skipRouter == true` → `preselectedGroups = pluginGroups.takeIf { it.isNotEmpty() }`, `routerHint = pluginGroups.toSet()` (NON scaricare i 4 gruppi incerti del `PreRouter` in `routerHint`, lasciando che BM25 `preload()` carichi solo i 1–3 strumenti davvero pertinenti!).
      - con `skipRouter == false` → `preselectedGroups = pluginGroups.takeIf { it.isNotEmpty() }`, `routerHint = preGroups + pluginGroups` (suggerimento al router remoto di casa, filtrato ai soli `registry.homeGroups`).

---

## 4. Precedenza ragionamento (PA-12) e `keepTurnModel` con router OpenRouter

### 4.1 Precedenza PA-12 (`PampaiSettingsStore.kt`, `AssistantSettingsViewModel.kt`, `AssistantEngine.kt`)
- Ordine tassativo di **PA-12**:
  1. **Scelta della conversazione** (`request.modelPolicy?.effort != null`)
  2. **Impostazione esplicita dell'utente** (un livello fisso impostato dall'utente; un livello esplicito già salvato con `thinkingAuto == false` resta finché l'utente non sceglie uno stile o passa ad «Automatico»)
  3. **Lo stile** (`settings.modelStyle.chosen` → `AiModelStyles.thinking(settings.modelStyle.style)`)
  4. **Euristica di PampAI** (attiva con «Automatico» acceso: `deep → HIGH`, `pre.confident && parts.isEmpty() && question.length < 90 → LOW`, altrimenti `MEDIUM`)
- Correggere il bug attuale in `AssistantEngine.kt:528` (`request.modelPolicy == null && !pampai.thinkingAuto` ignorava l'impostazione utente ogni volta che `modelPolicy` era valorizzato con `effort == null`!).
- Estrarre una funzione pura e ben testata (es. `resolveThinking(...)`) e collegare `AssistantSettingsViewModel.setThinking` (marca scelta esplicita + `thinkingAuto = false`), `applyModelStyle` (passa allo stile azzerando l'eventuale override esplicito precedente) e `setThinkingAuto(true)` (passa all'euristica automatica).

### 4.2 `keepTurnModel = true` su modelli router (`openrouter/free`, `openrouter/auto`)
- Verificare `DispatchAudit.kt` e `RuntimeBudgetCoordinator.kt` quando l'utente ha scelto un modello router (`ModelRouting.isRouter(identity.provider, identity.model)`):
  - Al passo 1 di un turno multi-passaggio il provider riceve `openrouter/free` e risponde con `servedModel` (es. `vendor/model:free`).
  - Al passo 2 `AiOrchestrator` (con `keepTurnModel = true`) invia direttamente `servedModel` sullo stesso `ProviderId.OPENROUTER` per tenere la cache calda.
  - Consentire questo passaggio **solo** quando `ModelRouting.isRouter(identity.provider, identity.model)` e `wire.provider == identity.provider` e `wire.model` corrisponde al `servedModel` del passo 1 (oppure al router stesso), mantenendo sempre `FreeOnlyGuard` attivo e lasciando inflessibile il blocco su tutti i modelli concreti!

---

## 5. Contatore del contesto (`ContextMeter.kt`, `AssistantEngine.kt`) — PA-02 e P-09

- Usare gli stessi dati coerenti in tutte e tre le fasi (bozza, primo invio, completamento):
  1. **Bozza (`AssistantEngine.estimateContext`):** costruire l'`AskInput` reale (stesso `systemPrompt`, `turnContext`, `conversation` ricostruita/in cache, `attachments`, `skipRouter`, `preselectedGroups`/`routerHint`) e chiamare **`orchestrator.previewRequest(input)`** (P-09)! Ricavare `tokens = preview.breakdown.total`, `model = preview.modelId`, `window = ContextMeter.window(first, preview.modelId)` (così sui router come `openrouter/free` la finestra resta `null` prima della risposta, come richiesto da `ContextRingTest`!).
  2. **Primo invio (`AssistantEngine.answer`):** sostituire `orchestrator.ask(input, progress)` con **`orchestrator.askWithRequestPreview(input, progress) { preview -> ... }`** (P-09), pubblicando `TurnContext(conversationId, ContextMeter.fromPreview(preview, first))` sul payload vero del giro 1 (dopo router/preload/riassunto/`attachmentFallback`).
  3. **Completamento (`AssistantEngine.finalContext`):** usare direttamente **`result.lastCallUsage`**, **`result.lastCallModel`** (`servedModel ?: model`) e **`result.lastCallContextWindow`** (filtrato con `ModelRouting.isRouter` se il provider non ha restituito `servedModel`), invece della vecchia intercettazione manuale in `usageSink`; fallback senza `usage`: `estimate.tokens + HistoryCompactor.estimateTokens(result.answer)`.
- In `ContextMeter.kt`: aggiornare `parts()`/`estimate()` per usare `HistoryCompactor.replay` (quando `longHistory` è attivo) ed esporre `fromPreview(preview, ready)` / `fromResult(result, ready, fallbackEstimate)`.

---

## 6. Prove d'uscita obbligatorie (tutti i test verdi `--rerun` sui 3 moduli)

Oltre ad aggiornare i test esistenti impattati (`PromptBuilderTest`, `RegistryHolderTest`, `MigrationsTest`, `Migration12To13Test` riga 241 `>= 13`, `ContextRingTest`/`ContextMeterTest` se serve), aggiungere prove dedicate e deterministiche (nomi `@Test` `< 50` caratteri) per **ogni** requisito di `piano.md`:

1. **Prompt & `turnContext`:**
   - Prompt di sistema `< 1.300` gettoni, senza `modello_avanzato`, senza contraddizioni, senza urla in maiuscolo, con `cerca_strumenti` e `apri_categoria`, con una riga per app collegata (e zero app collegate da bloccato).
   - `Message.System` **identico byte per byte** fra turno 1 e turno 2 con minuto cambiato, titolo auto-generato arrivato, categoria aperta e ricordi aggiornati; tutti questi dati presenti in `AskInput.turnContext`.
2. **Storia lunga, riavvio, rami, privati e ricordi (Room v14 + `AssistantEngine`):**
   - Conversazione di **10 domande** su `AssistantEngine` reale + riavvio (svuotando `memoryConversations` e ricreando l'engine sullo stesso DB Room) che ricorda la domanda 1.
   - `Edit`, `Regenerate` e `selectVersion`: riassunto (`branch_summaries`) isolato per ramo, zero contaminazione tra rami fratelli; `discardVersion` pulisce `exchange_records` e `branch_summaries`.
   - Turno privato (`private` / `research` / `privacy_invalidated`): escluso dal replay e dal riassunto, non contamina la cronologia.
   - **Ricordo tolto prima e dopo il riassunto** (D4 = B / PA-09 / C3): non viene mai scritto in `exchange_records` né in `branch_summaries`; a chat riaperta il ricordo tolto non c'è più in nessun messaggio inviato al provider (e revoca C3/esclusione lo tolgono subito anche a chat aperta).
   - **Sigillo `Exchange.fence`** salvato in Room e ripristinato dopo riavvio.
   - **PDF da 10 MB e foto in una chat lunga che si riapre:** salvati solo per riferimento (`attachmentRef`, 0 base64 in `pampai.db`, verifica dimensione DB e riga `messagesJson <= 128 KiB`), nessun caricamento in RAM del PDF vecchio sui turni successivi.
3. **Ricerca strumenti, `deferred`, `skipRouter` e `loadedTools`:**
   - App remote in `deferred` (fuori da `router` e `categories`, dentro `deferredCategories` e `cerca_strumenti`); `email` in `dispositivo`/`CONTATTI`; plugin su app differita funzionante.
   - `PreRouter` sicuro (carica subito gruppo/app) vs incerto con `skipRouter = true` (zero chiamata al router remoto, non apre 4 gruppi a caso, precarica via BM25); `loadedTools` persistiti in Room v14 e ricaricati al riavvio.
   - Banco finto multi-turno che verifica prefisso stabile (`Message.System` + prefisso `tools` + storia in coda) con la quota in cache attesa.
4. **PA-12, `keepTurnModel`, `ContextMeter`, `reuseIdenticalReads`, `attachmentFallback`:**
   - Tutti i 4 livelli di precedenza di PA-12 (conversazione > esplicito > stile > euristica, incluso il caso `modelPolicy != null` con `effort == null`, passaggio da esplicito a stile e ad Automatico).
   - `keepTurnModel = true` su `openrouter/free` con `servedModel` attraverso `DispatchAudit` + `RuntimeBudgetCoordinator` + `FreeOnlyGuard`.
   - `ContextMeter` coerente tra bozza (`previewRequest`), primo invio (`askWithRequestPreview`) e completamento (`result.lastCallUsage`/`lastCallModel`/`lastCallContextWindow`, finestra `null` prima della risposta su `openrouter/free`).
   - **`reuseIdenticalReads = true`:** due letture identiche nello stesso turno su `AssistantEngine` → lo strumento gira una volta sola e in `operations` c'è **una sola ricevuta** di lettura.
   - **`attachmentFallback`:** PDF allegato su provider che non legge documenti nativi (es. Groq) → testo estratto da `AttachmentReader.fallbackText` e consegnato al modello end-to-end.
5. **Migrazione Room `13 → 14` (`Migration13To14Test`):**
   - Blocca `13.json` (`identityHash = 9ff64085fbbcc282ac6d482bdb0de850`, SHA-256 `c0cb641388bd81d72f4e81fd8443e3142c590489b2a94285c7224e0d0a79db8b`) + migrazione reale da DB v13 popolato a v14 + `PRAGMA foreign_key_check` + `PRAGMA integrity_check` + verifica cascata `ON DELETE CASCADE` su `exchange_records` e `branch_summaries`.

---

## 7. Consegna attesa dall'implementatore
- Lavorare nel worktree `/home/builder/worktrees/pampai-f12-2a` su ramo `f12/2a-contesto-storia-prompt`.
- Eseguire via `gradle-slots` la suite completa `--rerun` sui 3 moduli (`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun --max-workers=2`) con 0 falliti, 0 errori, 0 saltati e tutti gli XML freschi.
- Scrivere il rapporto `docs/piano-4.0/F2a-report.md` (scelte, file modificati, schema v14, stima gettoni prompt, conteggi test, eventuali punti d'attenzione per i critici).
- Committare sul ramo `f12/2a-contesto-storia-prompt` e fare `git push -u origin f12/2a-contesto-storia-prompt` (nessun push su `main`).
