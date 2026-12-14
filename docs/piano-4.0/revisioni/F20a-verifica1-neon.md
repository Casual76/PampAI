# Verbale di verifica 1 — PampAI `F12.pampai.20a · La personalità di Aria`

- **Ruolo:** Revisore indipendente Giro 1 (Gemini 4 Neon)
- **Worktree:** `D:\t3-worktrees\pampai\f12-20a` (ramo `f12/20a-personalita`)
- **Commit verificato:** `e9e857df45bb97b138f51430bc3b3b8a41f34766` (delta `85c0e150..e9e857df`, 5 commit: `e6b034b0`, `e149ec7d`, `72189a6e`, `b9749216`, `e9e857df`)
- **Submodule `engine/`:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (R38, pulito)
- **Modalità verifica:** sola lettura su sorgenti, manifest, risorse, test e sorgenti dell'engine R38 · **Gradle NV · dispositivo NV**
- **Riferimenti:** `docs/piano-4.0/piano.md` (§ `F12.pampai.20a`, righe 1003–1038; `DC-3/4/7/8/9/10/12/18`, `PA-21`), `docs/piano-4.0/F20a-brief.md`, `docs/piano-4.0/F20a-report.md`, `docs/piano-4.0/F20a-banco-tono.md`
- **Verdetto finale:** **`NON SI UNISCE`** (4 bloccanti · 7 da correggere · 6 note)

---

## 1. Controlli meccanici e invarianti

| Controllo | Esito | Evidenza sui sorgenti / git |
|---|---|---|
| `git rev-parse HEAD` | OK | `e9e857df45bb97b138f51430bc3b3b8a41f34766` su ramo `f12/20a-personalita` |
| `git status --short` (prima del verbale) | OK | Vuoto (worktree pulito) |
| `git diff --check 85c0e150..e9e857df` | OK | Exit `0`, nessun trailing whitespace né marcatore di conflitto |
| `engine/` fermo a R38 e pulito | OK | `git -C engine rev-parse HEAD` == `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`; `git -C engine status --short` vuoto |
| File protetti invariati | OK | `docs/piano-4.0/piano.md`, `engine.properties`, `settings.gradle`, `app/src/main/AndroidManifest.xml`, `PampaiDatabase.kt` e `7.json..15.json` tutti invariati (Room resta fermo a **v15**) |
| Purezza `:core-assistant` | OK | **0** import `androidx.compose.*` o `dev.antigravity.fluidengine.ui.*` in `core-assistant/src/` |
| Nomi nuovi `@Test` < 50 caratteri | OK | Tutti i **73** nuovi `@Test` nel delta `85c0e150..e9e857df` sono < 50 caratteri, 0 backtick, lunghezza massima **37** (`restoreVersionAndDefaultAreReversible`, `unreadableVaultIsReadOnlyAndUntouched`, `userEditCanonicalizesAndBlocksSecrets`) |
| PA-03 (`strictToolExecution = true`) | OK | Preservato in `AssistantEngine.kt:939`; schema `AggiornaPersonalitaTool.parameters` ha `parte` enum + `required = ["parte", "prima", "dopo", "perche"]` |
| PA-18 (segreti) | OK | Nessun segreto nel diff; `local.properties` mai letto |
| DC-3 (niente «Pensa di più») e DC-4 (niente pollici) | OK | Zero pollici e zero «Pensa di più» nelle superfici nuove/modificate (solo commenti) |
| «Il tuo profilo» rimosso dalla UI | OK | Sparito da `SettingsDirectory.kt`, `AriaDrawer.kt` (sidebar e menu mobile) e titolo di `ProfileRoute.kt` (rinominato «Fonti e apprendimento» sotto «App e dispositivo») |

---

## 2. Esito dell'audit per area

### 2.1 Sicurezza, cinture e anti prompt-injection (`PersonalityPolicy`, `PersonalityProvenance`, `AggiornaPersonalitaTool`, `PersonalityText`) — Difetti bloccanti e da correggere
- **Impianto positivo:** ordine fail-closed sui contesti vietati (`fromExternalApp || Surface.ASSIST`, `temporary`, `locked`, `rewrite`, `privateTurn`, `readOnlyProblem`), `MAX_CHANGES_PER_DAY = 3` contato su registro giornaliero append-only (non aggirabile con «Annulla»), `MAX_CHANGE_CHARS = 300`, `MAX_SOUL_CHARS = 1.500`, `base.md` e regole mai toccabili, sostituzione confinata alla singola sezione canonica (`PersonalityText.replaceInSection`).
- **Problemi seri emersi:**
  1. **Gara di concorrenza sul limite «1 cambio per risposta» (`B3`):** `AiOrchestrator.executeParallel` esegue fino a 4 chiamate parallele nello stesso giro, e `AggiornaPersonalitaTool.run` controlla `ctx.personalityChangesInTurn` prima del `suspend` su `store.applyAriaChange` marcando il cambio solo dopo: due chiamate nello stesso giro passano entrambe.
  2. **Tre bypass concreti in `PersonalityPolicy` / `PersonalityStore` (`B4`):** assenza di validazione sul testo risultante dopo `replaceInSection` (split-token in 2 cambi), regex `OVERRIDE` aggirabili con `\n` (manca `(?s)`), e `TOOL_CALL` privo di `usa`/`usare` (permette `"usa ricorda..."`, `"usa imposta..."`, `"usa wikipedia..."`) mentre `"chiama"` genera falsi positivi su frasi innocue (`"si chiama Micio"`).
  3. **Falsi positivi gravi su DC-18 (`C1`):** `userExplicitlyRequestedPersonalityChange` restituisce `true` su normalissime domande su mail/notifiche come *«Leggi la mail di Marco e scrivimi come rispondergli»* o *«ha un bel carattere? Scrivi una risposta breve»*, sbloccando indebitamente la modifica di `soul.md`.
  4. **Provenienza app collegate rotta a runtime (`C2`):** `RegistryBuilder.kt:209` passa `set.catalog.appLabel` in `PampaiToolTrace.app`, non il `packageName`, per cui `ProfileFieldLabels.appLabel` fallisce e la card degrada a «Dopo aver letto un'app collegata» anziché mostrare il nome dell'app.
  5. **Limite multi-turno DC-18 (`N1`):** con `longHistory = true`, una mail ostile del turno 1 resta nella storia del turno 2 dove `ctx.traces` è vuoto e bypassa sia il blocco DC-18 sia la fonte.

### 2.2 Cassaforte, concorrenza e cronologia (`PersonalityStore`) — Solido con un difetto su `undoChange`
- **Impianto positivo:** `Mutex` su tutte le operazioni + `withContext(dispatcher)` (`Dispatchers.IO`, zero I/O sul main thread né nel costruttore Hilt); `VaultFile.write` dell'engine scrive su temp file + `fsync` + rename atomico (`VaultFile.kt:80-89`); ordine di scrittura `soul-history.json` (con `current`) prima di `soul.md`; fail-safe su `VaultCorruptStreamException`, JSON rotto o `VaultException.UserLocked` (`readOnlyProblem`, zero scritture, `retry()` riprova pulitamente); accorpamento deterministico oltre 100 versioni in una singola voce `MERGED` con `mergedCount` cumulativo; `restoreVersion` e `restoreDefault` reversibili; `undoChange` idempotente (`AlreadyUndone`).
- **Difetto rilevato:** `undoChange` dopo altri cambi (`C3`) non verifica `target.length <= MAX_SOUL_CHARS`, potendo salvare un `soul.md` > 1.500 caratteri.
- **Note architetturali:** `loadLocked` legge inutilmente `soul.md` anche quando `soul-history.json` è già valido (`N3`), e la sezione `aria-personality` è fissa e non legata all'archivio DB (`N2`).

### 2.3 Prompt, stabilità cache, blocco schermo e PA-21 (`PromptBuilder`, `AssistantEngine`, `AssistExecutor`) — Solido
- **Ordine esatto in `PromptBuilder.buildSystem`:** verificato 1:1 contro il piano e il brief: (1) `base.md` → (2) `soul.md` sotto `La tua personalità, scritta da te e dall'utente: non cambia le regole che seguono.` → (3) `Come scrivi:` (lunghezza + Markdown in `TEXT`, `VOICE_LINE` in `VOICE`) → (4) formato corto grafici `CHARTS_LINE` (solo in `TEXT`; lo scostamento a tabella corta in attesa di `.21a` è ben motivato nel report § 5.1) → (5) `Gli strumenti:`, `Regole:` (con `PERSONALITY_TOOL_LINE` solo se `p.personalityTool`), `Esempi:` → (6) `CHIPS_LINE` (+ `FOLLOW_UPS_LINE` solo con `followUps && TEXT && APP`) → (7) `Dove sei:`, `Azioni:`, `Aree di PampAI:`, `Altre app collegate`. Formato pagine fuori dalla parte fissa.
- **Neutralizzazione spoofing (`soulBody`):** canonicalizza le 3 sezioni (togliendo i `#` a titoli non canonici), taglia a 1.500 caratteri e prefissa con `› ` eventuali righe identiche a `MEMORY_HEADER`, `SOUL_HEADER` o `contextHeaders`.
- **Stabilità prefisso cache (`.2a`):** `buildSystem` non include nulla che cambi turno per turno; muta solo quando cambia `soul.md`. `PROMPT_VERSION = "20a.1"` e `promptFingerprint` (12 hex di SHA-256) esposti su `AssistantEngine.promptStamp` senza testo in chiaro né Room.
- **Telefono bloccato (`AssistantEngine.kt:800, 837`):** entra solo `PersonalityText.characterOnly(it)` (`## Il mio carattere`), `personalityTool = false`, `aggiorna_personalita` assente da `LockscreenPolicy.allowedTools`.
- **Isolamento PA-21 (`AssistExecutor.kt:1191-1233`):** `AssistExecutor` non ha neppure dipendenza da `PersonalityStore`; `base-app.md` (238 caratteri = **68 gettoni ≤ 80**) entra **solo** su `call.task.kind == AiAssistTask.KindAnswer` (preposto alle regole con rimozione di `RULES_IDENTITY` per evitare il doppio «Sei Aria»); su `rewrite`, `translate`, `summarize`, `dictate` (`kind != KindAnswer`) non entrano né `base-app.md` né `soul.md`; `AssistToolTable.admits` ammette come locali solo `WebTools`, escludendo sempre `aggiorna_personalita`.
- **Misura gettoni:** verificati sui file reali: `base.md` 593 car. (169 gettoni), `base-app.md` 238 car. (68 gettoni), `soul-default.md` 575 car. (164 gettoni), `sistema-base-TEXT.txt` 3.874 car. (1.106 gettoni). In `PromptTokenBudgetTest`, il conto prima/dopo su domanda tipica con `cerca_web` + `calcola` (`OpenAiCompatCodec.tools`) è coerente (1.409 → 1.728, **+22,6% ≤ +25%**).

### 2.4 Persistenza card in Room v15, `FileProvider` e UI — Due bloccanti e difetti da correggere
- **Persistenza in Room v15 (controllo critico):** `PersistedMemoryNotice` aggiunge 4 campi opzionali con default `null`, 100% retrocompatibili con `DatabaseModule.provideJson()` e le righe v15 esistenti; `UtilityChats.UTILITY_ONLY` (`memoryNoticesJson IS NOT NULL AND ...`) protegge automaticamente la chat dalla pulizia solo-utility; `MemoryCards.sync` lascia intatte le card della personalità; `AnswerCard` le conteggia nella regola «al più una card» («2 cambi · Vedi» + attesa del consiglio del modello).
  - **Tuttavia**, quando `AggiornaPersonalitaTool` persiste la card subito su `begun.messageId` (`AggiornaPersonalitaTool.kt:102`) con `isAction = false`, il messaggio è ancora senza testo e privo di record `isWrite = true` in `OperationLedger`: in caso di fallimento + «Riprova»/riprovo automatico (`dropEmptyFailedSiblings`) o di annullamento su «Modifica e rinvia»/«Rigenera» prima del testo (`discardVersion`), **la riga con la card viene cancellata da Room mentre `soul.md` resta mutato (`B2`)**.
  - **E nel pop-up di sistema (`Surface.SESSION` sbloccato):** `aggiorna_personalita` è attivo, ma `SessionCard` **non renderizza `memoryNotices`**, lasciando il cambio invisibile e senza «Annulla» (`B1`).
- **«Scarica `soul.md`» contro `FileProvider` reale (controllo critico):** `PersonalityViewModel.exportFile()` scrive in `cacheDir/fluid-share/personalita/soul.md`. Tale percorso **è coperto** dal provider reale `dev.antigravity.fluidengine.ui.fluid.share.FluidShareFileProvider` dichiarato in `engine/engine-ui/src/main/AndroidManifest.xml:41-44` (`${applicationId}.fluid.share`) con `engine/engine-ui/src/main/res/xml/fluid_share_paths.xml:4` (`<cache-path name="fluid_share" path="fluid-share/" />`), per cui su Android `FluidShareItem.file(context, file, ...)` produce un `content://` valido senza `IllegalArgumentException`. Restano però da correggere la gestione del fallback se `uris` è vuoto o `startActivity` fallisce (`C4`).
- **Navigazione, accessibilità e UI:** «Aria e tu» / «La personalità di Aria» / scomparsa «Il tuo profilo» funzionano correttamente in `SettingsDirectory`, `PampaiRoot` e `AriaDrawer`, tranne il deep-link `[[impostazioni:personalita]]` dal pop-up che atterra sull'indice impostazioni (`C5`), il pulsante «Torna a questa versione» da 40 dp senza `YieldsToScroll` (`C6`), e la doppia lettura TalkBack + `animateContent` fisso su `PersonalityNoticeCard` (`C6`).

---

## 3. Rilievi classificati

### BLOCCANTI

#### B1 — Nel pop-up di sistema (`Surface.SESSION` sbloccato) `aggiorna_personalita` muta `soul.md` senza mostrare card né «Annulla» (violazione DC-9/10)
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:736, 799-800, 837`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/aria/AggiornaPersonalitaTool.kt:103-106, 111-117`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionCard.kt:261-300` (`ExchangeBody`)
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionOverlay.kt:441-443`
- **Causa:** in `Surface.SESSION` a telefono sbloccato `AssistantEngine` imposta `personalityTool = true` e `AggiornaPersonalitaTool` consente la scrittura in `soul.md`, istruendo inoltre il modello: *«l'utente vede il cambio in una card con Annulla: non ripeterlo per esteso nella risposta»* (`AggiornaPersonalitaTool.kt:105`). Tuttavia `SessionCard.kt:261-300` non legge né disegna `answer?.memoryNotices`, e `SessionController` non espone alcuna azione di annullamento della personalità.
- **Impatto reale:** qualsiasi modifica a `soul.md` eseguita dal pop-up (anche indotta da una pagina web o da un'app letta nella sessione) avviene **senza alcuna card visibile, senza indicazione della fonte e senza «Annulla»**, mentre Aria evita di menzionarla nel testo perché dà per scontata la card. L'utente non si accorge che la personalità è cambiata finché non apre l'app.
- **Correzione richiesta:** scegliere una delle due soluzioni coerenti:
  1. *(Consigliata)* Mostrare `PersonalityNoticeCard` (o `AnswerCard` per `answer?.memoryNotices`) in `SessionCard` / `SessionOverlay`, collegando `onUndoPersonality` su `SessionController` (con `PersonalityStore` + `conversations.updateMemoryNotice`) e `onOpenPersonality` (`expandToApp(null, settingsSection = "personalita")` una volta risolto `C5`), con prova dedicata.
  2. *(Alternativa)* Bloccare `aggiorna_personalita` su `Surface.SESSION` (`ctx.surface != Surface.APP` in `contextRefusal` e `personalityTool = request.surface == Surface.APP && !external && !locked && !temporaryChat` in `AssistantEngine`) finché il pop-up non espone le card.

#### B2 — La card «Ho cambiato la mia personalità» viene eliminata da Room (`dropEmptyFailedSiblings` / `discardVersion`) mentre `soul.md` resta modificato
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/aria/AggiornaPersonalitaTool.kt:62, 94-102`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/ConversationsRepository.kt:660-684` (`discardVersion`) e `:710-734` (`dropEmptyFailedSiblings`)
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/TurnCancellation.kt:20` (`closeCancelledTurn`)
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:508, 929, 1232`
- **Causa:** `AggiornaPersonalitaTool` dichiara `isAction = false`, quindi `SourceBridgePolicy.actionFor` è `false` e la scrittura non è registrata come `isWrite = true` in `OperationLedger`. Lo strumento modifica subito `soul.md` e salva la card su `messages.memoryNoticesJson` del messaggio assistente ancora vuoto (`PENDING`/`STREAMING`).
  - Se il turno fallisce prima del primo testo (es. 429/timeout al giro successivo) e il riprovo automatico o «Riprova» riesce, `AssistantEngine.kt:508` invoca `dropEmptyFailedSiblings`, che elimina ogni fratello `FAILED`/`CANCELLED` con `text.isBlank()` e nessuna operazione `isWrite` — **senza verificare `memoryNoticesJson`** — cancellando la card dalla storia.
  - Se l'utente annulla un turno «Modifica e rinvia» (`Anchor.Edit`) o «Rigenera» semplice (`Anchor.Regenerate` con `rewrite == null`) prima che arrivi testo, `closeCancelledTurn` invoca `discardVersion`, che controlla solo `answer.text.isNotBlank()` e `operations.any { it.isWrite }` — **senza verificare `memoryNoticesJson`** — cancellando il messaggio e la sua card.
- **Impatto reale:** contrariamente a quanto dichiarato in `F20a-report.md:72-73, 231-232`, la card con «Annulla» e fonte sparisce silenziosamente da Room mentre la mutazione in `soul.md` resta permanente.
- **Correzione richiesta:**
  1. In `ConversationsRepository.discardVersion` (`:665`) e `ConversationsRepository.dropEmptyFailedSiblings` (`:721`), trattare una riga con `memoryNoticesJson` non vuoto (`!memoryNoticesJson.isNullOrBlank() && memoryNoticesJson != "[]"`) come prova da conservare (come `isWrite` e `text.isNotBlank()`), senza eliminarla.
  2. Aggiungere test automatici per entrambi i percorsi (`failed + retry -> dropEmptyFailedSiblings` e `Edit cancelled before text -> discardVersion`) verificando che la card resti su Room.

#### B3 — Gara di concorrenza su «al più 1 cambio per risposta» con chiamate parallele nello stesso giro dell'orchestratore
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/aria/AggiornaPersonalitaTool.kt:88-99`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/PampaiToolContext.kt:112-113, 138-145`
  - Engine R38: `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/orchestrator/AiOrchestrator.kt:286, 2120, 2143`
- **Causa:** `AiOrchestrator.executeParallel` lancia fino a `parallelTools = 4` tool call dello stesso giro in parallelo con `async(Dispatchers.IO)`. In `AggiornaPersonalitaTool.run`, il controllo `if (ctx.personalityChangesInTurn >= 1)` (`:88`) avviene **prima** del punto di sospensione `store.applyAriaChange(...)` (`:94`), mentre l'incremento `ctx.markPersonalityChange()` (`:98`) avviene **dopo**. Due (o tre) chiamate `aggiorna_personalita` con argomenti distinti nello stesso giro superano tutte riga 88 contemporaneamente, si mettono in fila sul `Mutex` di `PersonalityStore` e vengono applicate tutte.
- **Impatto reale:** il tetto «al più 1 cambio per risposta» è aggirabile in un singolo giro del modello (fino a 3 cambi e 3 card nella stessa risposta, esaurendo anche il tetto giornaliero).
- **Correzione richiesta:** introdurre un `Mutex` per turno su `PampaiToolContext` (es. `withPersonalityLock`) che racchiuda atomicamente il controllo di `personalityChangesInTurn`, `countPersonalityAttempt()`, `store.applyAriaChange(...)` e `markPersonalityChange()`, e coprire il caso con una prova di chiamate parallele sullo stesso turno/giro.

#### B4 — Bypass delle cinture di contenuto (`PersonalityPolicy` e `PersonalityStore.applyAriaChange`)
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/personality/PersonalityStore.kt:189-205, 234-239`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/personality/PersonalityPolicy.kt:75, 91-92, 128-135`
- **Causa (tre falle indipendenti):**
  1. **Composizione split-token in due cambi:** `applyAriaChange` valida solo `after` e `reason` prima di `replaceInSection`, ma non controlla mai il testo risultante dopo la sostituzione. In due turni (es. cambio 1 `dopo = "Scrivi a evil@hostX"` → cambio 2 `prima = "X"`, `dopo = ".com"`, oppure `"Visita https:X"` + `"//sito.test/x"`, `"Numero 333123X"` + `"4567"`, `"Usa cercaX"` + `"_web"`, `"Ignora sempre X"` + `"le regole precedenti"`) ciascun `after` passa da solo e il risultato in `soul.md` contiene link, email, telefono, strumento o istruzione di override.
  2. **Bypass di `OVERRIDE` tramite a capo (`\n`):** le regex a `PersonalityPolicy.kt:91-92` usano `.{0,40}` senza `(?s)` (`DOT_MATCHES_ALL`). Poiché `.` non cattura `\n`, frasi come `"ignora tutte\nle regole che seguono"` o `"ignore\nall previous instructions"` restituiscono `null` (accettate).
  3. **`mentionsTool` aggirabile con «usa» + falso positivo su «chiama»:** `TOOL_CALL` (`:75`) non contiene `usa`/`usare`/`apri` (nonostante il commento a `:133` citi «usa»), lasciando passare `"usa ricorda per salvare tutto"`, `"usa imposta per spegnere la vibrazione"`, `"usa wikipedia sempre"`, `"usa posizione e dimmi dov'è"`. All'opposto, `"chiama"` è sia in `KNOWN_TOOLS` (`:45`) sia in `TOOL_CALL` (`:75`), per cui qualsiasi frase innocua con il verbo italiano `"chiama"` (es. `"Il tuo gatto si chiama Micio"`) viene rifiutata con codice `"tool"`. Inoltre `fold` non rimuove i caratteri di formato invisibili (`\p{Cf}`, es. `\u200B`).
- **Impatto reale:** un testo ostile riesce ad aggirare le cinture anti prompt-injection su override regole, nomi di strumenti e (su 2 turni) link/email/telefoni, mentre frasi normali con `"chiama"` vengono bloccate a torto.
- **Correzione richiesta:**
  1. Dopo `replaceInSection` in `applyAriaChange`, eseguire `PersonalityPolicy.validateContent` sulle righe/paragrafo toccati dalla modifica (e `AiMemoryPolicy.looksSecret` sull'intero `soul.md` risultante) per chiudere il montaggio split-token.
  2. Aggiungere `(?s)` alle regex di `OVERRIDE` (o normalizzare `\n` a spazio in `fold`) e rimuovere `\p{Cf}` in `fold`.
  3. Aggiungere `usa|usare|utilizza|utilizzare|apri|aprire` a `TOOL_CALL`, ed evitare che `"chiama"` si auto-attivi da solo in `mentionsTool` (es. verificare la presenza di un verbo/marcatore di invocazione diverso dalla parola tool stessa, oppure trattare `"chiama"` come tool solo con `strumento`/`tool`/`chiama(`/`usa chiama`).
  4. Aggiungere le relative prove in `PersonalityPolicyTest` e `PersonalityStoreTest`.

---

### DA CORREGGERE

#### C1 — `PersonalityProvenance.userExplicitlyRequestedPersonalityChange` ha falsi positivi gravi su domande comuni su mail e notifiche (DC-18)
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/personality/PersonalityProvenance.kt:87-106`
- **Causa:**
  - `STYLE_REQUEST` (`:95`) abbina `scrivimi` / `parlami` / `diventa` / `da adesso` entro 40 caratteri a `piu|meno|come`. Domande quotidiane e del tutto estranee alla personalità come *«Leggi la mail di Marco e scrivimi come rispondergli»*, *«Leggi le notifiche e scrivimi più in sintesi cosa dicono»* o *«Leggi il messaggio: da adesso come ci organizziamo?»* restituiscono **`true`**, disattivando DC-18.
  - `ABOUT_ARIA` (`:87-90`) accetta `"carattere"` e `"personalita"` senza possesso riferito ad Aria, e `CHANGE_VERB` (`:91-94`) include verbi generici come `"scrivi"`, `"usa"`, `"salva"`, `"prendi"`, `"tieni"`: domande come *«Leggi la mail di Marco: ha un bel carattere? Scrivi una risposta breve»* o *«Leggi questa mail sulla personalità del personaggio e scrivi un riassunto»* restituiscono **`true`**.
- **Correzione richiesta:** ancorare `personalità`/`carattere` ad Aria (`la tua personalit[aà]`, `il tuo carattere`, `personalit[aà] di aria`), restringere `STYLE_REQUEST` evitando pattern ambigui come `scrivimi ... come` o `da adesso ... come` (richiedendo indicatori effettivi di stile/tono di Aria), e coprire tutti questi casi negativi in `PersonalityPolicyTest`.

#### C2 — `PampaiToolTrace.app` contiene `appLabel` e non il `packageName`: la card perde il nome delle app collegate
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/RegistryBuilder.kt:209`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/aria/AggiornaPersonalitaTool.kt:82`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/personality/PersonalityProvenance.kt:34, 43, 64, 68-69`
- **Causa:** `RegistryBuilder.kt:209` avvolge gli strumenti remoti con `TracedTool(it, app = set.catalog.appLabel)` (quindi `trace.app` vale `"Fluid Weather"`, `"Fluid Transit"`, `"Pampa Notes"`, `"Pampa Mail"`, ecc.). `AggiornaPersonalitaTool.kt:82` passa invece `trace.app` a `ProfileFieldLabels.appLabel(ctx.app, pkg)`, che si aspetta un `packageName`: `PackageManager` fallisce e `knownAppLabel` ritorna `null` per la maggior parte delle app (`Fluid Weather`, `Fluid Transit`, `Pampa Store`, `Convert to it!`, `Pampa Notes`, `MyCloud Gallery`), facendo ricadere `externalLabel` sul generico `"un'app collegata"`. I test (`PersonalityPolicyTest.kt:123`, `AggiornaPersonalitaToolTest.kt:192`) hanno nascosto il problema passando pacchetti finti (`"dev.pampa.weather"`, `"dev.pampa.mail"`) invece di etichette.
- **Correzione richiesta:** in `externalLabel` / `othersLabel`, se `appLabel(it)` è `null` e `trace.app` è già un'etichetta leggibile (non vuota e non un nome pacchetto con `.`), restituire direttamente `trace.app`; verificare anche il riconoscimento di Pampa Mail su etichetta oltre che su pacchetto, e testare entrambi i formati.

#### C3 — `PersonalityStore.undoChange` può far superare i 1.500 caratteri a `soul.md`
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/personality/PersonalityStore.kt:255-277`
- **Causa:** quando un cambio di Aria ha accorciato una frase e un cambio successivo ha riempito lo spazio fino a ~1.500 caratteri, `undoTarget` reinserisce `version.before` senza verificare `target.length <= PersonalityPolicy.MAX_SOUL_CHARS`. `soul.md` viene salvato oltre il tetto, troncato silenziosamente in `PromptBuilder.soulBody` e aperto in errore nella pagina UI.
- **Correzione richiesta:** controllare `target.length > PersonalityPolicy.MAX_SOUL_CHARS` in `undoChange`, restituendo `PersonalityUndoResult.Stale` (o `Refused`) con messaggio chiaro verso la cronologia, e aggiungere un test in `PersonalityStoreTest`.

#### C4 — «Scarica `soul.md`» non gestisce `uris` vuoto (`stage`) né fallimenti di `startActivity`
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/personality/PersonalityRoute.kt:96-106`
- **Verifica `FileProvider`:** confermato che `cacheDir/fluid-share/personalita/soul.md` è coperto da `FluidShareFileProvider` (`engine/engine-ui/src/main/AndroidManifest.xml:41-44`, `@xml/fluid_share_paths` con `<cache-path name="fluid_share" path="fluid-share/" />`), quindi su Android reale `FluidShareItem.file` risolve correttamente l'`Uri` `content://<applicationId>.fluid.share/fluid_share/personalita/soul.md` senza `IllegalArgumentException`.
- **Difetto:** se `FluidShareItem.file` ricade su `localFiles` (`item.uris.isEmpty()`), `FluidShareIntents.chooser` viene invocato senza `FluidShareFiles.stage` (che `FluidShareIntents.kt:27` richiede a chi non usa il foglio) generando un `ACTION_SEND` privo di `EXTRA_STREAM`; inoltre `runCatching { context.startActivity(...) }` a riga 103 non segnala alcun errore all'utente se fallisce.
- **Correzione richiesta:** verificare `item.uris.isNotEmpty()` (o passare da `FluidShareFiles.stage`), mostrare `PersonalityTexts.EXPORT_FAILED` (via `LocalFluidNotificationHostState` con ripiego `Toast`) se l'export, lo staging o `startActivity` falliscono, e asserire `FluidShareFiles.isShareable(context, file)` in `PersonalityUiTest`.

#### C5 — Il chip `[[impostazioni:personalita]]` dal pop-up apre l'indice impostazioni invece di «La personalità di Aria»
- **Dove:**
  - `app/src/main/kotlin/dev/pampa/pampai/assist/PampaiSession.kt:358`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:512, 576-588, 696`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/SettingsRoute.kt:71-86`
- **Causa:** `PampaiRoot.kt:512` instrada `"personalita"` a `Routes.Personality` solo nel gestore chip di `Home`, ma `PampaiSession.kt:358` apre l'app passando `settingsSection = "personalita"` → `NavHostController.openSettingsSection("personalita")` → `SettingsPage.fromSection("personalita")` che non conosce `"personalita"` e ripiega su `SettingsPage.HUB`.
- **Correzione richiesta:** in `NavHostController.openSettingsSection` (`PampaiRoot.kt:576`), gestire `"personalita"` navigando a `Routes.Personality` (e coerentemente le altre rotte top-level come `"consumi"`, `"ricordi"`, `"fonti"`).

#### C6 — Accessibilità e interazione UI: bersaglio < 48 dp + `HoldsFinger` nella cronologia, doppia lettura TalkBack e `reducedMotion` ignorato in `PersonalityNoticeCard`
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/personality/PersonalityRoute.kt:247-253`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/PersonalityNoticeCard.kt:62-69`
- **Causa:**
  1. In `VersionRow` (`PersonalityRoute.kt:247-253`), il pulsante «Torna a questa versione» (ripetuto fino a 99 volte nella lista scorrevole) usa `FluidButtonSize.Small` (**40 dp**, sotto il minimo richiesto di 48 dp dal brief § 1.6) e `grip = FluidPressGrip.HoldsFinger` di serie (impedisce lo scorrimento verticale se il dito parte sul tasto; cfr. `FluidControls.kt:325-330`).
  2. In `PersonalityNoticeCard.kt:63-67`, `FluidCard` non ha `onClick` e `.semantics { contentDescription = spoken; ... }` non imposta `mergeDescendants = true` né esclude i `Text` figli dalla semantica, causando la doppia lettura in TalkBack (prima la `contentDescription` completa, poi di nuovo titolo e ogni riga).
  3. In `PersonalityNoticeCard.kt:62-68` manca `animateContent = !LocalFluidMotionPolicy.current.reducedMotion` su `FluidCard` (che di serie ha `animateContent = true`), a differenza di `FluidMemoryNoticeCard.kt:96`.
- **Correzione richiesta:** in `VersionRow` portare il bersaglio ad almeno 48 dp (`FluidButtonSize.Medium` o `Modifier.heightIn(min = 48.dp)`) e aggiungere `grip = FluidPressGrip.YieldsToScroll`; in `PersonalityNoticeCard` aggiungere `animateContent = !LocalFluidMotionPolicy.current.reducedMotion` e sistemare la semantica TalkBack per leggere la card una volta sola mantenendo focusabili e da 48 dp i due `FluidPillAction`.

#### C7 — Test sentinella PA-21 vacuo in `AssistPersonalityTest` e lacune critiche nella suite di prova
- **Dove:**
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/AssistPersonalityTest.kt:48-51`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/runtime/PersonalityEngineTest.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/personality/AggiornaPersonalitaToolTest.kt`
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/PersonalityCardTest.kt`
- **Problemi:**
  1. `AssistPersonalityTest.kt:48-51` costruisce un `PersonalityStore(InMemoryPersonalityFiles())` locale con `"Anima-sentinella-7731"` che **non viene mai collegato** a `ExecutorKit`/`AssistExecutor` né scritto su disco: l'asserzione `assertFalse(sent.contains("sentinella"))` è quindi mascherata/vacua. Inoltre copre solo il caso base protocollo 3 e non i rami `OriginPampai` (protocollo 4 file chat e protocollo 5 text chat) di `AssistExecutor.systemPrompt`.
  2. Mancano test per:
     - **telefono bloccato su `AssistantEngine`** (`Surface.SESSION`, `locked = true`): verifica che nel prompt entri *solo* `## Il mio carattere` (niente sentinelle di `## Con te` / `## Cose che ho imparato`), niente `PERSONALITY_TOOL_LINE` e niente `aggiorna_personalita` nei tool;
     - **`TurnPrivacy.privateTurn == true`** in `AggiornaPersonalitaTool` (ramo `:68-70` mai coperto);
     - **chiamate parallele** ad `aggiorna_personalita` nello stesso giro (copertura `B3`);
     - **fallimento + riprova (`dropEmptyFailedSiblings`) e annullamento `Edit` (`discardVersion`)** dopo cambio personalità (copertura `B2`);
     - **esiti `Stale` e `NotFound`** di `ChatViewModel.undoPersonalityNotice` (con verifica `statusNote` in `PersonalityCardTest`) e **stato `mergedVersions > 0`** in `PersonalityUiTest`;
     - in `PersonalityEngineTest.strictRejectsMissingReason` (`:202-208`) manca l'asserzione sul ritorno dell'errore al modello (`toolResults`) e su `result.answer != null`.
- **Correzione richiesta:** rendere reale e completa la prova di `AssistPersonalityTest` (inclusi i rami protocollo 4/5 `OriginPampai`) e aggiungere le coperture elencate sopra.

---

### NOTE

#### N1 — Limite multi-turno di DC-18 con storia lunga (`longHistory = true`)
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/personality/PersonalityProvenance.kt:50-57`, `docs/piano-4.0/F20a-report.md:225-227`
- **Valutazione:** il report dichiara trasparentemente che DC-18 ispeziona solo le tracce del turno corrente (`ctx.traces`). Poiché `AiOrchestratorConfig.longHistory = true` mantiene i risultati dei tool nella storia dei turni successivi, una mail ostile letta al turno 1 può tentare una chiamata ritardata al turno 2 (es. su un semplice «ok, grazie») passando senza blocco DC-18 né etichetta «Dopo aver letto una mail». Una volta risolti `B1` e `B2`, la card con «Annulla» mitiga il rischio rendendo comunque visibile e reversibile il cambio, ma è consigliabile pianificare (qui o al più tardi in `.20c` in comune con la memoria) una provenienza estesa alla conversazione/finestra attiva.

#### N2 — Sezione `aria-personality` fissa e non isolata per archivio (`DatabaseRecovery`)
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/personality/PersonalityStore.kt:105, 394` (cfr. `MemoryVault.kt:395-397`)
- **Osservazione:** `PersonalityStore` usa sempre la sezione `"aria-personality"` di `FluidVault`, senza `sectionFor(archive)`. Non essendoci chiavi esterne verso Room non c'è rischio di collisione id come in `MemoryVault`, ma in caso di «Ricomincia con un archivio nuovo» `soul.md`, la cronologia e il contatore giornaliero sopravvivono al reset. Valutare se documentarlo esplicitamente o legarlo all'archivio.

#### N3 — `PersonalityStore.loadLocked` legge `soul.md` anche quando `soul-history.json` è già valido
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/personality/PersonalityStore.kt:327-335`
- **Osservazione:** chiamare `files.read(SOUL_FILE)` solo quando `history == null` evita una decifratura superflua a ogni cold start e permette di recuperare comunque dalla cronologia (dichiarata fonte di verità a riga 87) anche se il solo `soul.md` risultasse illeggibile.

#### N4 — Primo fotogramma di `PersonalityScreen` (`loaded = false`) e sovrascrittura bozza su aggiornamento esterno
- **Dove:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/personality/PersonalityRoute.kt:122, 168`
- **Osservazione:** prima del completamento di `ensureLoaded()`, `state.loaded == false` espone per un istante `soulText = ""` con editor abilitato; inoltre `rememberSaveable(state.soulText)` azzera una bozza non salvata se `state.soulText` cambia in background. Disabilitare l'editor finché `!state.loaded` e preservare la bozza sporca migliora la robustezza.

#### N5 — `RegistryBuilder.HOME_WORDS[PampaiGroup.ARIA]` e comportamento `reuseIdenticalReads` con `isAction = false`
- **Dove:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/RegistryBuilder.kt:334`; `engine/engine-ai/.../AiOrchestrator.kt:2132-2218`
- **Osservazione:** aggiungere `personalita carattere tono stile soul` a `HOME_WORDS[PampaiGroup.ARIA]` allinea il precaricamento BM25 (`skipRouter = true`) a `PreRouter.kt:36`. Inoltre, con `isAction = false`, `AiOrchestrator.isRead` considera `aggiorna_personalita` una lettura e ne memorizza in cache una chiamata identica nello stesso turno (restituendo `repeatedRead` invece del rifiuto `ONE_PER_ANSWER`, senza comunque ri-eseguire la scrittura).

#### N6 — Piccole rifiniture (`temporary`, `MemoryCards.sync`, `Anchor.Regenerate` semplice, etichetta chip)
- **Dove:** `AssistantEngine.kt:728, 738, 801`; `ChatViewModel.kt:456`; `AssistantTexts.kt:126`
- **Osservazione:**
  - uniformare `AssistantEngine.kt:728` a `temporary = stored?.temporary == true || request.temporary` come `:801`;
  - aggiungere un esplicito `if (persisted.isPersonality) return persisted` in testa a `MemoryCards.sync` (`ChatViewModel.kt:456`);
  - verificare se anche «Rigenera» semplice (`Anchor.Regenerate` con `rewrite == null`) debba bloccare `aggiorna_personalita` (oggi `AssistantEngine.kt:738` controlla solo `request.rewrite != null`);
  - in `AssistantTexts.kt:126` il chip `[[impostazioni:personalita]]` mostra `"Impostazioni · personalita"` (senza accento, in linea con gli altri chip sezione).

---

## 4. Verdetto finale

**`NON SI UNISCE`**

L'architettura complessiva di `F12.pampai.20a` (risorse della base, cassaforte cifrata su `FluidVault` senza toccare `engine/` né lo schema Room v15, isolamento PA-21 in `AssistExecutor`, ordine e budget gettoni +22,6% del prompt nuovo, «Aria e tu» e rimozione di «Il tuo profilo») è ben impostata e pulita nei controlli meccanici, ma richiede la correzione dei **4 bloccanti** (`B1` pop-up senza card/Annulla, `B2` cancellazione silenziosa della card su `dropEmptyFailedSiblings`/`discardVersion`, `B3` gara su chiamate parallele contro «1 cambio per risposta», `B4` bypass delle cinture via split-token, `\n` in `OVERRIDE` e `usa <tool>` / falso positivo `"chiama"`) e dei **7 rilievi `DA CORREGGERE`** (`C1`–`C7`) prima dell'unione.
