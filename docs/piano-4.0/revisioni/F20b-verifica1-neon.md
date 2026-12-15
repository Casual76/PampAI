# Verifica indipendente Giro 1 · `F12.pampai.20b — Comandabile dalla chat`

- **Revisore:** verifica indipendente (Giro 1, sola lettura su codice, test e configurazione)
- **Modalità:** **Gradle NV · dispositivo NV** (nessun build, nessun test eseguito, nessun emulatore/dispositivo/adb, nessuna lettura di `local.properties` o segreti)
- **Worktree:** `D:\t3-worktrees\pampai\f12-20b` (ramo `f12/20b-comandabile`)
- **Base (`5c15c529`):** `5c15c529e069b04e17b5b5eea1a2cb267f006b87`
- **HEAD verificato:** `c1139fbb189159f5e0c6883e9740859af46c1859` (`5c15c529..c1139fbb`)
- **Engine verificato:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`v4.0.0-r38`, pulito)

## Verdetto

**`DA CORREGGERE`**

L'architettura complessiva è ben progettata e tutti i controlli meccanici sono verdi: il catalogo unico (`PampaiSettingCatalog`, 32 voci in 11 sezioni) alimenta sia `impostazioni_pampai` sia lo schema stretto `additionalProperties: false` di `imposta`; i contesti vietati (`fromExternalApp`, `Surface.ASSIST`, `locked`, `temporary`, `rewrite`, `TurnPrivacy.privateTurn`) falliscono chiusi prima di ogni logica; `"imposta"` è in `PampaiConfirmationGate.NEVER_TRUSTED` con `isAction = false` (DC-20); `TracedTool` maschera gli argomenti che sembrano segreti (`AiMemoryPolicy.looksSecret`); le card in chat e nel pop-up sono separate da `MemoryChangesCard` senza doppie `statusNote` e sincronizzate in Room v15 con `SettingChangesStore` cifrato fail-safe in `FluidVault`; «Cosa ho cambiato» è su `FluidScreen` con vetro, stato vuoto, stato illeggibile con «Riprova» e bersagli da 48 dp.

L'audit approfondito ha tuttavia individuato **2 rilievi `BLOCCANTI`** (bypass della conferma col tocco PA-06/Classe B/K7 tramite `imposta(azione = "annulla")`, e `tetto_spesa` che scrive solo DataStore scavalcando `SpendCapCoordinator` così il limite giornaliero non entra in vigore fino al riavvio) e **4 rilievi `DA CORREGGERE`** (`voiceUndo` senza finestra di 5 minuti sull'ultimo messaggio della chat, `EngineConversationCleanup` che dimentica `sessionConversationId` nel pop-up e lascia partire `autoTitle` prima di cancellare, `permesso_android` dal pop-up che apre Android Settings sotto la finestra della `VoiceInteractionSession` senza `hide()`, e tre bug di pianificazione in `SettingChangePlanner` su `azioni_fidate`, `oggi` e `tetto_spesa`) da correggere prima del merge.

---

## 1. BLOCCANTI

### B-1 · `imposta(azione = "annulla")` scavalca la conferma col tocco su soldi e permessi (PA-06 / Classe B / K7), il tetto dei 3 cambi e la visibilità «Dopo aver letto…»
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/aria/ImpostaTool.kt:98-108` e `:141-152`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingChangeExecutor.kt:208-224` e `:279-284`
- **Scenario concreto:**
  In `ImpostaTool.run`, la riga `if (action == "annulla") return@withSettingsLock undo(executor, ctx, key)` (`ImpostaTool.kt:100`) esegue immediatamente `executor.undoLatest(ctx.conversationId, key)` → `undoLocked(id)` **senza alcuna conferma col tocco (`confirmSafety`)**, prima del controllo `ctx.settingChangesInTurn >= MAX_CHANGES_PER_MESSAGE` (`:102`), senza chiamare `ctx.markSettingChange()`, senza verificare `sourceLabel` / `OTHERS_MESSAGES` e senza aggiungere alcuna card sul messaggio corrente. Questo apre quattro bypass concreti (anche da prompt injection dopo aver letto una pagina web, una mail o una notifica nella stessa chat):
  1. **PA-06 / `solo_gratuiti` → `off` senza tocco:** se `freeOnly` era `false` e in questa chat è stato acceso `solo_gratuiti = on` (Classe A, senza tocco — persino nello stesso turno!), una chiamata `imposta(chiave = "solo_gratuiti", azione = "annulla")` rimette `freeOnly = false` **senza `confirmSafety`**.
  2. **Soldi / `tetto_spesa` e `modello` a pagamento senza tocco:** se in questa chat l'utente ha impostato `tetto_spesa = 20` (da `null`) o è passato da un modello OpenRouter a pagamento a `openrouter/free`, una chiamata `imposta(chiave = "tetto_spesa", azione = "annulla")` o `imposta(chiave = "modello", azione = "annulla")` rimuove il tetto di spesa o riattiva il modello a pagamento **senza `confirmSafety`**.
  3. **Permessi / K7 (`consenso_app` `Denied → Allowed`) senza tocco:** se in questa chat l'utente ha bloccato un'app che era `Allowed` (`consenso_app = "App:blocca"`), una chiamata `imposta(chiave = "consenso_app", azione = "annulla")` richiama `ports.setAppConsent(pkg, Allowed)` riportando l'app bloccata direttamente a `Allowed` **senza `confirmSafety`**, violando sia la Classe B sia K7.
  4. **Invisibilità e superamento dei 3 cambi:** il modello può annullare fino a `MAX_ATTEMPTS_PER_MESSAGE` (6) cambi in una sola risposta, e quando ciò accade dopo una lettura esterna (`sourceLabel != null`) non compare alcuna card sticky «Dopo aver letto…» sul messaggio corrente (si aggiorna silenziosamente solo la card vecchia su un messaggio precedente).
- **Proposta di correzione:**
  - Prima di applicare `azione = "annulla"` in `ImpostaTool`, ispezionare il `SettingChangeRecord` candidato (`peekLatestUndo`) e:
    1. contarlo nel tetto dei 3 cambi per messaggio (`settingChangesInTurn >= MAX_CHANGES_PER_MESSAGE` e `markSettingChange()`);
    2. richiedere sempre `ctx.confirmSafety(NAME, title, detailConFonte)` quando il ripristino di `beforePayload` produce un effetto di Classe B (`freeOnly = false`, qualunque cambio di `tetto_spesa`, un modello OpenRouter non gratuito, qualunque cambio di `consenso_app` — e valutare per `consenso_app` se lo sblocco da `Denied` debba anche rispettare K7);
    3. se `sourceLabel != null`, esporre la fonte nel foglio di conferma (Classe B) e mostrare una card sticky «Dopo aver letto ‹fonte›» sul messaggio corrente (oppure rifiutare `azione = "annulla"` su letture non fidate per `come_risponde` / voci sensibili).
  - Aggiungere test dedicati in `ImpostaConfirmationClassTest` e `ImpostaSafetyBeltsTest`.

### B-2 · `tetto_spesa` scavalca `SpendCapCoordinator`: il limite giornaliero impostato o annullato dalla chat non blocca le richieste fino al riavvio
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingComponents.kt:125`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/usage/SpendCapCoordinator.kt:150-218` e `:326-340`
  - Confronto: `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/usage/UsageViewModel.kt:198-211`
- **Scenario concreto:**
  All'avvio dei dati `SpendCapStartupStep` esegue `SpendCapCoordinator.syncFromSettings()`, che porta `synced = true`, salva `activeLimit` in memoria e scrive la riga `BudgetCap(id = USER_DAILY_CAP_ID)` in `BudgetLedger` (Room). Da quel momento `SpendCapCoordinator.refreshIfDayChangedLocked` (`SpendCapCoordinator.kt:328-337`) usa solo `activeLimit` e non rilegge più DataStore; `RuntimeBudgetCoordinator` applica il blocco duro al 100 % esclusivamente sulla riga in `BudgetLedger`.
  `SettingComponents.writePampai("spendCap")` (`SettingComponents.kt:125`) invece chiama direttamente `pampai.setSpendCapDailyRequests(value.toIntOrNull())`, bypassando completamente `SpendCapCoordinator.setDailyRequestCap(limit)`:
  - se l'utente imposta «metti il tetto di spesa a 5 richieste al giorno» e conferma col tocco, `PampaiSettingsStore` si aggiorna e «Consumi» (`observeStatus()`) mostra addirittura `Blocked100` oltre la 5ª richiesta, ma **`BudgetLedger` non ha alcun tetto** e PampAI continua a inviare richieste (anche a pagamento su OpenRouter) finché il processo non viene riavviato;
  - viceversa, rimuovere, alzare o annullare un tetto già raggiunto lascia `BudgetLedger` bloccato sul vecchio limite fino al riavvio.
  `ImpostaConfirmationClassTest.spendCapNeedsTap` legge soltanto `pampai.current().spendCapDailyRequests` senza esercitare `SpendCapCoordinator`, lasciando invisibile il disallineamento.
- **Proposta di correzione:**
  - Aggiungere `suspend fun setSpendCap(limit: Int?): Boolean` in `SettingPorts`: in `AppSettingPorts` iniettare `dagger.Lazy<SpendCapCoordinator>` e chiamare `spendCap.get().setDailyRequestCap(limit)` (che aggiorna atomicamente e in modo fail-closed sia DataStore sia `BudgetLedger` sotto `syncLock`, come fa `UsageViewModel.setDailyCap`); in `SettingComponents.writeOrFail` delegare `"spendCap"` a `ports.setSpendCap(...)`.
  - Aggiungere un test che verifichi l'allineamento di `SpendCapCoordinator` / `BudgetLedger` dopo `imposta("tetto_spesa", ...)` e dopo «Annulla».

---

## 2. DA CORREGGERE

### C-1 · «Annulla» locale (`voiceUndo`) non applica la finestra di 5 minuti sull'ultimo messaggio della chat (`onLast`) e può annullare vecchi cambi o voci di Classe B
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingChangeExecutor.kt:291-300`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:484-490`
- **Scenario concreto:**
  In `SettingChangeExecutor.voiceUndo` (`:295`):
  ```kotlin
  val onLast = lastAssistantMessageId?.let { id -> open.filter { it.messageId == id } }.orEmpty()
  ```
  A differenza del ramo di ripiego `recent` (`:297`), `onLast` **non controlla `now - it.atMillis in 0..VOICE_WINDOW_MILLIS`**. Se l'ultimo messaggio di una conversazione aperta giorni o settimane prima aveva applicato un cambio reversibile (es. `suggerimenti = off`, `solo_gratuiti = on`, `tetto_spesa = 20`, `consenso_app = "App:blocca"`), inviare o pronunciare «annulla» o «torna indietro» in quella chat viene intercettato localmente e annulla quel vecchio cambio senza alcuna conferma (potendo persino spegnere `freeOnly`, rimuovere il tetto o ri-autorizzare un'app bloccata ad `Allowed`). Inoltre, in `AssistantEngine.voiceUndo` (`:486`) mancano per difesa in profondità i controlli espliciti `request.surface == Surface.ASSIST || request.rewrite != null` (anche se normalmente coperti da `fromExternalApp` e `Anchor.Regenerate`).
- **Proposta di correzione:**
  - Applicare il vincolo `now - it.atMillis in 0..VOICE_WINDOW_MILLIS` anche a `onLast`.
  - Escludere dall'annullamento silenzioso senza tocco di `voiceUndo` i cambi il cui ripristino rientra nella Classe B (`freeOnly = false`, `tetto_spesa`, modello a pagamento, `consenso_app` verso `Allowed`), lasciando proseguire la richiesta verso il percorso con conferma esplicita.
  - Aggiungere `request.surface == Surface.ASSIST || request.rewrite != null` in `AssistantEngine.voiceUndo` e coprire i casi (scadenza > 5 min, contesti vietati) in `SettingVoiceUndoEngineTest`.

### C-2 · `cancella_chat` e `cancella_cronologia` non puliscono `runtime.sessionConversationId` nel pop-up e lanciano `autoTitle` prima di cancellare la chat corrente
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:493-507` (`EngineConversationCleanup`)
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:1235-1266` (`finishTurn`)
  - Confronto: `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantRuntime.kt:436-441`, `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:103,131-137`
- **Scenario concreto:**
  1. `EngineConversationCleanup.deleteConversation(id)` (`AssistantEngine.kt:495`) chiama `runtime.selectConversation(null)` se `runtime.activeConversationId.value == id`, ma **non azzera `runtime.sessionConversationId`** quando la conversazione cancellata è quella aperta nel pop-up (`Surface.SESSION`). Analogamente `deleteAll()` (`:501`) chiama solo `runtime.selectConversation(null)` e mai `runtime.selectSessionConversation(null)`. Dopo una cancellazione dal pop-up (o cancellando dall'app una chat aperta nel pop-up), `SessionController.conversationId` resta agganciato a un id non più esistente in Room.
  2. Quando `cancella_chat(corrente)` o `cancella_cronologia` accodano la cancellazione in `runAfterTurn` (`finally`, `:465`), `finishTurn` (`:1256-1266`) lancia comunque `autoTitle(...)` su `runtime.scope` (spendendo una richiesta al modello e quota di budget) e `launchAfterTurn` per una chat che sta per essere eliminata un millisecondo dopo nel `finally`.
- **Proposta di correzione:**
  - In `EngineConversationCleanup.deleteConversation(id)` aggiungere `if (runtime.sessionConversationId.value == id) runtime.selectSessionConversation(null)`, e in `deleteAll()` chiamare anche `runtime.selectSessionConversation(null)`.
  - Esporre un flag su `PampaiToolContext` (es. `deletesCurrentConversation`) per saltare `launchAfterTurn` e `autoTitle` in `finishTurn` quando la chat corrente è già in coda per essere eliminata.

### C-3 · `permesso_android` dal pop-up (`Surface.SESSION`) lascia la finestra dell'overlay sopra le Impostazioni di Android
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingChangePlanner.kt:424-436`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingChangeExecutor.kt:169-170`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingPorts.kt:203-206`
  - `app/src/main/kotlin/dev/pampa/pampai/assist/PampaiSession.kt:108-112` e `:364-374`
- **Scenario concreto:**
  Per `chiavi` e per `permesso_android = "assistente"`, `SettingChangePlanner` usa `SettingOp.OpenPage(...)` → bus `SettingsPageRequests` → `PampaiSession` chiama `onChip(...)`, che apre la pagina e chiude l'overlay con `hide()`.
  Per tutti gli altri 9 permessi (`microfono`, `calendario`, `contatti`, `posizione`, `chiamate`, `notifiche`, `accesso_notifiche`, `non_disturbare`, `impostazioni_sistema`), invece, `SettingChangePlanner` usa `SettingOp.OpenSystem(permission)` → `AppSettingPorts.openSystemPage` chiama direttamente `context.startActivity(intent)` (`ApplicationContext`, `FLAG_ACTIVITY_NEW_TASK`) **senza avvisare `PampaiSession` né chiamare `hide()`**. Sul dispositivo la schermata di sistema si apre dietro la finestra della `VoiceInteractionSession` (`TOUCHABLE_INSETS_FRAME`), restando coperta dal pop-up finché l'utente non lo chiude a mano; inoltre su Android 14+ avviare un'Activity dal contesto applicativo mentre è visibile solo la sessione vocale è più fragile rispetto al lancio dalla sessione (`startActivity` / `startAssistantActivity` + `hide()`).
- **Proposta di correzione:**
  - Passare `surface` a `openSystemPage(permission, surface)` (o instradare `OpenSystem` sul bus `SettingsPageRequests` con prefisso/tipo dedicato) in modo che su `Surface.SESSION` sia `PampaiSession` ad avviare l'intent di `SystemSettingsPages.intent(context, permission)` e chiamare `hide()`.

### C-4 · Bug di pianificazione su `azioni_fidate`, `oggi` e `tetto_spesa` in `SettingChangePlanner`
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingChangePlanner.kt:315-339` (`planTrusted`)
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingChangePlanner.kt:274-286` (`planToday`)
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingChangePlanner.kt:352-358` (`planSpendCap`)
- **Scenario concreto:**
  1. **`azioni_fidate` (`planTrusted`, righe 325–332):** quando `current` contiene già uno o più tool (es. `{"evento_crea"}` o `{"evento_crea", "promemoria_crea"}`) e il modello invoca `imposta(chiave = "azioni_fidate", valore = "messaggio_prepara")` (con `azione = "imposta"`, valore di default), `next` diventa `setOf("messaggio_prepara")`. Poiché `next.size > current.size` è falso (`1 > 1` o `1 > 2`), il ramo `else` imposta il riepilogo **`"Ho tolto «messaggio_prepara» dalle azioni fidate"`** — esattamente il contrario dell'operazione eseguita. Inoltre `azione = "ripristina"` su `azioni_fidate` non è gestita e cade nell'`else` (`current + tool`) aggiungendo invece di svuotare/ripristinare.
  2. **`oggi` (`planToday`, righe 278–286):** `words == listOf("tutto")` viene valutato prima di `request.action == "togli"`. Di conseguenza `imposta(chiave = "oggi", azione = "togli", valore = "tutto")` («togli tutto da Oggi») **attiva tutte e 4 le sezioni** invece di svuotarle (`emptySet()`).
  3. **`tetto_spesa` (`planSpendCap`, riga 356):** `v.filter { it.isDigit() }.toIntOrNull()` concatena indistintamente tutte le cifre presenti nella stringa, ignorando segno negativo, separatori decimali e più numeri: `"-50"` diventa `50`, `"10,5"` o `"10.5"` diventa `105`, `"da 20 a 30"` diventa `2030`. Su un'impostazione della famiglia **Soldi** va applicato un parsing stretto.
- **Proposta di correzione:**
  - In `planTrusted`: gestire `azione == "ripristina"` (`emptySet()`), e scegliere il `summary` in base a `request.action` (`"togli"` → `"Ho tolto «$tool»..."`, `"aggiungi"` → `"Ho aggiunto «$tool»..."`, `"imposta"` → `"Ho impostato «$tool» come azione fidata"` / `"Ho aggiunto..."` se prima era vuoto).
  - In `planToday`: gestire `request.action == "togli" && words == listOf("tutto")` → `emptySet()`, e usare `words.distinct()` prima di `named.size != words.size`.
  - In `planSpendCap`: validare con una regex stretta per un solo intero positivo (es. `^(\d+)(?:\s+(?:richiest[ae]|al giorno|giornaliere?))*$`), rifiutando segni negativi, decimali o numeri multipli.

---

## 3. NOTE

### N-1 · `AppSettingPorts.memoryAutoSave()` non chiama `ensureOpen()` prima di `observeAutoSave().first()`
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingPorts.kt:170`, `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/MemoryRepository.kt:160-165` e `:530-534`.
- **Dettaglio:** `MemoryRepository.setAutoSave` apre la cassaforte tramite `readyBookOrNull()`, mentre `observeAutoSave()` restituisce `null` finché lo stato è `MemoryVaultState.NotOpened`. Chiamare `memory.get().ensureOpen()` prima di `observeAutoSave().first()` in `AppSettingPorts.memoryAutoSave()` evita rifiuti spuri se invocato prima dell'apertura pigra.

### N-2 · `impostazioni_pampai` da bloccato legge ancora l'elenco `azioni_fidate`
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/settings/SettingChangeExecutor.kt:343`.
- **Dettaglio:** Quando `locked == true`, `currentLabel` nasconde correttamente `come_risponde`, `chiavi` e `consenso_app`, ma espone i nomi grezzi di `pampaiStore.current().trustedActions`. Se fra le azioni fidate è presente uno strumento di un'app collegata, il prefisso/nome dello strumento trapela anche da bloccato. Restituire `null` (o solo il conteggio) quando `locked == true` chiude l'ultimo spigolo di privacy.

### N-3 · Piccole rifiniture di accessibilità, etichette e no-op ridondanti
- **TalkBack in «Cosa ho cambiato»** (`feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/SettingChangesRoute.kt:131-138`): aggiungere `Modifier.semantics { contentDescription = "Annulla cambio: ${record.title}" }` al `FluidButton` «Annulla» così nella navigazione TalkBack per controlli ogni tasto è distinguibile dal successivo.
- **Etichetta chip `[[impostazioni:cambi]]` e `[[impostazioni:consensi]]`** (`feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AssistantTexts.kt:126`): oggi mostra `"Impostazioni · cambi"` / `"Impostazioni · consensi"`; formattare `"cambi"` → `"Cosa ho cambiato"` e `"consensi"` → `"App collegate"` rende coerente la nomenclatura.
- **Tempo verbale nelle voci di cancellazione in cronologia** (`SettingChangePlanner.kt:386,393`): `"Cancello questa chat"` / `"Cancello tutta la cronologia delle chat"` rimangono al presente anche giorni dopo in «Cosa ho cambiato» (meglio `"Ho cancellato..."`).
- **False modifiche su default impliciti** (`SettingChangePlanner.kt:200-203` e `:256-271`): se `chatModels[GROQ]` era `null` (default `qwen/qwen3.8-27b`) o `thinkingChoice` era `null` (default `auto`), chiedere il valore già effettivo non viene intercettato da `unchangedOrReady` e crea una card `X → X` (`Automatico → Automatico`).

### N-4 · Copertura test e punti ciechi emersi
- Tutte le prove del core usano `FakeSettingPorts` e `RecordingCleanup`: non vengono esercitati `AppSettingPorts`, `SpendCapCoordinator` (`B-2`) né `EngineConversationCleanup` (`C-2`).
- Aggiungere test mirati per: `imposta(azione = "annulla")` su voci Classe B e con `sourceLabel` (`B-1`), `voiceUndo` oltre i 5 minuti (`C-1`) e in contesti vietati, `come_risponde` con `togli:` e guardia DC-18 (`OTHERS_MESSAGES`), `servizio = openrouter` con `freeOnly = true` e modello a pagamento (rifiuto `:165`), `azioni_fidate` con `togli` / `nessuna` / sostituzione (`C-4`), e `consenso_app` con `sblocca` (K7) e `Allowed → Denied → Undo`.

### N-5 · Interazione fra `come_risponde` in `imposta` e il limite 1 cambio/risposta di `.20a`
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/aria/ImpostaTool.kt:98-102`.
- **Dettaglio:** `come_risponde` applica tutte le cinture `PersonalityPolicy` e il tetto giornaliero di 3 cambi in `PersonalityStore`, ma non condivide `ctx.personalityChangesInTurn` / `ctx.withPersonalityLock` con `aggiorna_personalita` (consentendo fino a 3 cambi di `come_risponde` in una singola risposta). Unificare il contatore/lucchetto con `.20a` mantiene uniforme la regola «un cambio di personalità per risposta».

### N-6 · Discrepanza documentale in `F20b-report.md`
- **Dove:** `docs/piano-4.0/F20b-report.md:11-12`.
- **Dettaglio:** Il report cita «due import Compose già presenti su `main` (`search/PampaiSearch.kt`, `chat/ChatShareFiles.kt`)»: nella scansione dell'albero `:core-assistant/src/main/kotlin` risultano **0** import di `androidx.compose.*`, `dev.antigravity.fluidengine.ui.*` o `dev.antigravity.fluidengine.ai.ui.*`.

---

## 4. Controlli meccanici

| Controllo | Esito | Dettaglio |
|---|---|---|
| `HEAD` e ramo | **PASS** | `c1139fbb189159f5e0c6883e9740859af46c1859` su `f12/20b-comandabile` |
| `git diff --check 5c15c529..c1139fbb` | **PASS** | Exit 0, output vuoto (zero spazi finali o conflitti) |
| Sottomodulo `engine/` | **PASS** | Fermo e pulito su `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`v4.0.0-r38`) |
| File protetti invariati | **PASS** | Nessuna modifica a `engine.properties`, `settings.gradle`, `docs/piano-4.0/piano.md`, `AndroidManifest.xml` (zero nuovi permessi) |
| Schemi Room `7.json..15.json` e versione DB | **PASS** | Invariati; `PAMPAI_DB_VERSION = 15` (`PampaiDatabase.kt:521`) |
| Import Compose / `engine-ui` / `engine-ai-ui` in `:core-assistant` | **PASS** | 0 occorrenze in `core-assistant/src/main/kotlin` |
| Nomi nuovi `@Test` < 50 caratteri (`5c15c529..c1139fbb`) | **PASS** | **62** nuovi `@Test`, 0 con lunghezza ≥ 50; nome più lungo: `plainAnnullaWithoutChangesAsksModel` (**35** caratteri, in `SettingVoiceUndoEngineTest.kt`) |

---

## 5. Verifica delle parti conformi (nessuna regressione rilevata)

- **Contesti vietati (`ImpostaTool.kt:75-80,154-160` + `AssistToolTable.kt` + `LockscreenPolicy.kt:45`):** `fromExternalApp`, `Surface.ASSIST`, `locked`, `temporary`, `rewrite` e `TurnPrivacy.privateTurn` sono bloccati fail-closed prima di qualsiasi pianificazione o conferma; `imposta` è escluso da `AssistToolTable` (non è in `WebTools` e ha `awaitsConfirmation = true`) e da `LockscreenPolicy.allowedTools`; `impostazioni_pampai` legge da bloccato senza dati personali e senza chiavi/consensi app.
- **Classe A indipendente da `actionsEnabled` (DC-20):** `ImpostaTool.isAction = false`, non chiama `requireActions()`, copre tutte le voci della tabella `piano.md:1050` (incluse `azioni`, `azioni_fidate`, `politica_dati_openrouter`); `NEVER_TRUSTED` include `"imposta"` (`PampaiConfirmationGate.kt:39`); `planTrusted` rifiuta sempre `!canTrust(tool)` e nomi non esistenti / senza `needsConfirmation`.
- **Chiavi e segreti:** nessun accesso a `AiKeyStore` in lettura/scrittura da parte di `imposta`; `AiMemoryPolicy.looksSecret` è applicato a `valore` e `motivo` su ogni chiave (`SettingChangePlanner.kt:37`) e gli argomenti sensibili sono oscurati anche nelle tracce salvate su disco (`ToolSupport.kt:245-248`).
- **3 cambi per messaggio e `Mutex`:** serializzati via `ctx.withSettingsLock` (`ImpostaTool.kt:98`), con tetto di 3 cambi e 6 tentativi per risposta (fatto salvo il percorso `azione = "annulla"` segnalato in `B-1`).
- **Provenienza «Dopo aver letto…» e card in chat/pop-up:** `PersonalityProvenance.classify` copre letture web/notifiche/mail/app, `untrustedInput` e `priorOthersSource`; `AnswerCard` (`AnswerChipRow.kt:202-215`) e `MemoryNoticeCards` (`ChatMessages.kt:574`) separano sempre le card `KIND_SETTING_CHANGED` da `MemoryChangesCard`, senza doppie `statusNote` e senza riportare il `ModelTip` dopo «Chiudi»; `SettingNoticeCard` rispetta `reducedMotion` e usa `FluidPillAction` da 48 dp; l'undo tra «Cosa ho cambiato» e card in chat/pop-up è sincronizzato bidirezionalmente tramite `SettingChangeExecutor.syncCard` e `undoFromCard`.
- **TTS sulla risposta locale «annulla»:** `AssistantRuntime.kt:283-299` osserva `combine(stateFlow, settingsStore.settings)` e legge `AssistantState.Done.answer` quando `speakReplies == true && lastModeFlow.value == AskMode.VOICE`, quindi la risposta locale di `answerLocally` viene letta ad alta voce (incluso il caso in cui l'annullamento riaccende `lettura_risposte`).
- **Preferenze nuove rispettate a runtime:** `webSearchViaProvider` è applicata in `AssistantEngine.kt:802` preservando la precedenza del kill-switch remoto `PampaiFlags.WebSearch`; `replyNotifications` è rispettata da `AssistantNotifications.showResult` (`AssistantNotifications.kt:96`); `todaySections` è persistita e letta con default `meteo, trasporti`.
- **R8 / `@Serializable`:** `SettingChangeRecord`, `SettingChangesFile` e `PersistedMemoryNotice` usano `ignoreUnknownKeys = true` con serializzazione reificata `kotlinx.serialization` e `SettingChangesStore` protegge la cassaforte in modalità fail-safe read-only su file corrotto o illeggibile.
