# F12.pampai.3 «La memoria che funziona» — seconda verifica indipendente C1–C14 (Neon)

- **Worktree / ramo / HEAD:** `D:\t3-worktrees\pampai\f12-3`, `f12/3-memoria`, HEAD `c1f98ff` (diff `73bb675..c1f98ff`, 40 file, +3677/−451).
- **Metodo:** letti `docs/piano-4.0/F3-correzioni.md`, `docs/piano-4.0/revisioni/F3-critica-opus.md`, `docs/piano-4.0/revisioni/F3-critica-sol.md` e `docs/piano-4.0/F3-correzioni-report.md`; ispezionati per intero i file modificati e i loro chiamanti (`MemoryJournal`, `MemoryRoomSync`, `MemoryVault`, `MemoryRepository`, `MemoryMigrationStartupStep`, `DatabaseRecovery`, `DurableEntities`/`DurableFoundation`/`ExclusionScopes`, `ResearchRunner`/`ResearchSources`/`ResearchProfile`/`ResearchForeground`/`TurnPrivacy`, `AssistantEngine`/`AssistantRuntime`/`MemoryExtractorFactory`/`MemoryProvenance`/`AriaTools`/`ConversationsRepository`, `ChatViewModel`/`ChatComposer`/`PampaiRoot`/`HistoryViewModel`/`SessionController`/`PampaiSession`, `MemoryViewModel`/`MemoryRoute`/`ProfileViewModel`/`ProfileRoute`/`ProfilePresentation`) e le classi di `engine-ai`/`engine-ai-memory`/`engine-ai-ui` di riferimento. Verificati direttamente su disco i 122 XML, lo schema Room v8, il sottomodulo `engine/` e le firme APK `debug`/`prova`. Nessun sorgente modificato, nessun commit, nessun Gradle rilanciato.

---

## Verdetto

**NON SI UNISCE.**

Il giro C1–C14 chiude in modo pulito la maggior parte dei rilievi del primo giro (in particolare C1, C4, C7, C9, C10, C13, C14 e gran parte di C3, C5, C6, C8, C11, C12). Restano però **2 difetti gravi bloccanti** (uno dei quali è una regressione trasversale introdotta proprio da questo giro che blocca ClasseViva e Fluidify appena si usa «Dimentica e non imparare più» su un ricordo di chat normale) e **3 difetti medi** su C3, C5 e C11 che vanno chiusi prima del merge.

---

## Rilievi bloccanti

### G1 — Grave (regressione C2/C12) · «Dimentica e non imparare più» su un qualunque ricordo di chat normale blocca tutte le fonti di ricerca (ClasseViva e Fluidify)

- **Dove:** [MemoryRoomSync.kt:89-99](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/memory/MemoryRoomSync.kt:89), [MemoryRepository.kt:316-325](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/MemoryRepository.kt:316), [ExclusionScopes.kt:30-37](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/durable/ExclusionScopes.kt:30).
- **Meccanismo esatto:**
  1. Un ricordo estratto da una chat normale ha chiavi come `scuola.classe`, `cibo.dieta`, `casa.citta`, `nome` (cfr. [AiMemoryExtractor.kt:249](D:/t3-worktrees/pampai/f12-3/engine/engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/AiMemoryExtractor.kt:249)).
  2. Quando l'utente tocca **«Dimentica e non imparare più»** su quel ricordo nella pagina Memoria, `MemoryRepository.forget(id, exclude = true)` crea `AiMemoryExclusion(key = "scuola.classe")` (con `grant = null`, `record = null`) e chiama `sync.excludedInResearch(exclusion, removed)`.
  3. `MemoryRoomSync.excludedInResearch` scrive in `aria_exclusions` la riga `ProfileExclusion(key = "memoria:scuola.classe|||", field = "scuola.classe", grantId = null, recordKey = null, unmapped = false)`.
  4. In [ExclusionScopes.kt:30-37](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/durable/ExclusionScopes.kt:30):
     ```kotlin
     fun blocksRead(e: ProfileExclusion, field: String?, grant: String?, grants: List<SourceGrant>): Boolean {
       if (e.unmapped) return true
       if (!sourceMatches(e, grant, grants)) return false
       if (e.field == null) return true
       val relatedFields = family(e.field) ?: return true // Unmapped legacy fields cannot safely narrow source reads.
       ...
     }
     ```
     Poiché `e.grantId == null` (`sourceMatches == true`) e `ExclusionScopes.family("scuola.classe") == null` (la mappa `family` conosce solo `fluidify.*` e `cv.*`), **`blocksRead` restituisce `true` per ogni `ResearchRead` di qualunque fonte e area**.
- **Impatto reale:** dal momento in cui l'utente esclude un singolo argomento di chat (es. `cibo.dieta` o `scuola.classe`), `DurableFoundation.readAllowed(read)` diventa `false` ovunque: **tutte le ricerche, i rinnovi, i turni con profilo (`TurnPrivacy.check`) e perfino il collegamento di nuove fonti (`ResearchSources.connect`) su ClasseViva e Fluidify falliscono con `EXCLUDED` / `SOURCE_EXCLUDED` / `TurnPrivacyInvalidated`**. Le prove di C2/C12 non lo vedono perché usano sempre il campo `fluidify.history_records` (presente in `ExclusionScopes.family`).
- **Correzione attesa:** `MemoryRoomSync.excludedInResearch` deve scrivere in `aria_exclusions` solo le esclusioni che riguardano davvero la ricerca (`exclusion.grant != null`, `exclusion.record != null`, oppure un `field` riconosciuto da `ExclusionScopes.family(field) != null` / presente in `aria_profile` con prove di ricerca), mai chiavi puramente di chat con `grantId == null`. Aggiungere una prova: `forgetAndExclude` su un ricordo di chat con chiave `cibo.dieta` → `ResearchSources.connect` e una ricerca `fluidify.history_records` / `cv.grades` continuano a funzionare regolarmente.

---

### G2 — Grave (C2 incompleto) · `aria_profile` e `AiMemoryBook` divergono ancora su aggiornamenti (`KindUpdated`), «Annulla» di un aggiornamento e correzione di `USER_STATEMENT`

- **Dove:** [MemoryRepository.kt:244-272](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/MemoryRepository.kt:244), [MemoryRepository.kt:441-471](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/MemoryRepository.kt:441), [MemoryRoomSync.kt:50-54](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/memory/MemoryRoomSync.kt:50), [AssistantEngine.kt:464-471](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:464).
- **Perché succede:** `AssistantEngine.kt:464` continua a iniettare `turnPrivacy.promptBlockWithout { item -> memorySnapshot.memories.any { MemoryRoomSync.linked(it, item) } }` nel prompt anche quando la cassaforte è pronta, togliendo dal blocco di `aria_profile` solo le righe che combaciano per valore/testo con i ricordi presenti adesso nel prompt del book. Qualunque riga rimasta `ACTIVE` in `aria_profile` con un valore diverso da quello corrente nel book entra quindi sia in `ResearchProfile.retrieve` sia nel prompt reale. Tre percorsi concreti producono esattamente questo:
  1. **«Annulla» su un fatto di ricerca aggiornato (`OutcomeUpdated` → `undo`):**
     - Ricerca 1 salva `P1 (field = "fluidify.history_records", value = "Ascolta jazz")` → `ACTIVE` in `aria_profile`, ricordo `M1` nel book.
     - Ricerca 2 aggiorna lo stesso campo con `P2 (value = "Ascolta rock")` → `AiMemoryBook.remember` sostituisce `M1` **mantenendo lo stesso `id = M1.id`** (`OutcomeUpdated`, [AiMemoryBook.kt:332-355](D:/t3-worktrees/pampai/f12-3/engine/engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/AiMemoryBook.kt:332)), e `rememberResearch` mette `P2 = ACTIVE`.
     - L'utente tocca **«Annulla»** (`MemoryRepository.undo(noticeId)`): `AiMemoryBook.undo` ripristina `M1` al valore `"Ascolta jazz"` **con lo stesso `id = M1.id`** ([AiMemoryBook.kt:476](D:/t3-worktrees/pampai/f12-3/engine/engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/AiMemoryBook.kt:476)).
     - [MemoryRepository.kt:467-468](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/MemoryRepository.kt:467) fa `val after = book.memories.value.map { it.id }.toSet(); sync.forgotten(before.filter { it.id !in after })`: **`M1.id` è ancora in `after`**, quindi la lista è **vuota** e `P2 ("Ascolta rock")` resta `ACTIVE` (con revisione più alta di `P1`).
     - Al turno successivo, `ResearchProfile.retrieve` restituisce il fatto annullato `"Ascolta rock"` e `promptBlockWithout` (che vede nel book solo `"Ascolta jazz"`) **reinserisce `"Ascolta rock"` nel prompt**.
  2. **Sostituzione di un fatto di ricerca (`OutcomeUpdated` in `rememberResearch` e `answer`):**
     - Già subito dopo Ricerca 2 (anche senza «Annulla»), `DurableFoundation.commit` non sostituisce `P1` e `settlePending` attiva `P2` lasciando **entrambi** `P1 ("Ascolta jazz")` e `P2 ("Ascolta rock")` `ACTIVE` in `aria_profile`.
     - `promptBlockWithout` scarta `P2` (presente nel book) ma **lascia entrare nel prompt il vecchio `P1 ("Ascolta jazz")` sostituito** accanto al nuovo `"Ascolta rock"`. E se l'utente poi fa «Dimentica» su `M1 ("Ascolta rock")`, `sync.forgotten` marca solo `P2`, lasciando `P1` `ACTIVE` (resurrezione del valore vecchio).
  3. **Correzione dalla pagina Memoria di un `USER_STATEMENT` creato dal Profilo:**
     - `ResearchProfile.correct` scrive `USER_STATEMENT "media 7"` in `aria_profile` e un ricordo `Manual` nel book.
     - Se l'utente corregge quel ricordo dalla pagina Memoria in `"Voti: media 9"`, [MemoryRoomSync.kt:53](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/memory/MemoryRoomSync.kt:53) filtra `it.kind != "USER_STATEMENT"`, quindi `"media 7"` resta `ACTIVE` in `aria_profile`.
     - Al turno successivo `ResearchProfile.retrieve` restituisce ancora `"media 7"` e il prompt contiene sia `"media 9"` (dal book) sia il vecchio `"media 7"` (da `aria_profile`).
- **Correzione attesa:**
  - In `MemoryRepository.undo`, rilevare anche i ricordi sostituiti a parità di `id` (`val afterById = book.memories.value.associateBy { it.id }; val changed = before.filter { old -> val now = afterById[old.id]; now == null || now.text != old.text || now.value != old.value }`), marcare `FORGOTTEN` in `aria_profile` la versione annullata e riattivare/allineare quella ripristinata se presente.
  - Su `OutcomeUpdated` (in `rememberResearch` e `answer`) marcare `SUPERSEDED` i precedenti `ProfileItem` `ACTIVE` dello stesso campo prima di attivare il nuovo.
  - In `MemoryRoomSync.supersededInResearch`, gestire anche `USER_STATEMENT` (o aggiornare/superare l'item corrispondente in `aria_profile` quando il ricordo viene corretto dalla pagina Memoria).
  - Ancora meglio: quando la cassaforte è pronta, non fare affidamento su `aria_profile` come fonte parallela di testo nel prompt (oppure filtrare `promptBlockWithout` tenendo solo fatti che sono effettivamente vivi nel book, mai fatti assenti dal book!). Aggiungere prove per tutti e tre gli scenari (aggiornamento, annulla di aggiornamento, correzione di `USER_STATEMENT`).

---

## Rilievi medi

### M1 — Medio (C3) · `memory.prompt` e `memoryFenced` non verificano `aria_grants`, e una revoca con errore di scrittura sul book viene persa senza entrare in `MemoryJournal`

- **Dove:** [MemoryRepository.kt:195-208](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/MemoryRepository.kt:195), [MemoryRepository.kt:356-386](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/MemoryRepository.kt:356), [ResearchSources.kt:186-195](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/research/ResearchSources.kt:186), [AssistantEngine.kt:1166-1188](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:1166).
- **Il problema:**
  1. Né `MemoryRepository.prompt(question)` né `AssistantEngine.memoryFenced` verificano che i `grant` delle prove (`memory.evidence`) siano ancora `enabled` in `aria_grants` (controllano solo la presenza dell'ID in `book.memories.value`).
  2. Se la cassaforte è `Ready` ma la scrittura su disco fallisce durante `ResearchSources.revoke(grantId)` (stesso scenario di C1: disco pieno / lock keystore), `MemoryRepository.forgetFromGrant` vede `book != null`, non scrive niente in `MemoryJournal`, `book.forgetFromGrant` lancia `IOException`, e `ResearchSources.forgetGrantInMemory` ingoia l'eccezione ([ResearchSources.kt:192](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/research/ResearchSources.kt:192)). Risultato: il grant è revocato in Room, il registro `MemoryJournal` è vuoto, il ricordo resta nel book e continua a entrare nel prompt.
  3. A cassaforte `Unreadable`, `MemoryRepository.forgetAll()` e `forgetFromApp()` registrano l'intento in `MemoryJournal` senza aggiornare `aria_profile` in Room (e `ResearchProfile.retrieve` non controlla il journal), quindi i fatti in `aria_profile` restano usabili finché la cassaforte non riapre.
  4. `memoryFenced` non ricontrolla dopo lo stream / prima di `conversations.complete`, e un turno con `sourcedInPrompt.isNotEmpty()` ma `turnPrivacy.privateTurn == false` lascia `turnSafe = true` (la risposta può finire in `previousAnswer` dell'estrattore del turno successivo).
- **Correzione attesa:** (a) in `MemoryRepository.forgetFromGrant`/`forgetFromApp`/`forgetAll`/`setAppBlocked`, registrare in `MemoryJournal` anche quando la scrittura sul book `Ready` fallisce (o scrivere nel journal prima del book e togliere solo dopo il successo); (b) filtrare/verificare in `MemoryRepository.prompt` e in `memoryFenced` che tutti i `grant` delle prove siano ancora `enabled` in `aria_grants`.

### M2 — Medio (C5) · La sonda `SENTINEL` per la cassaforte persa muta il book prima di rimuovere i segni (non idempotente in caso di crash)

- **Dove:** [MemoryMigrationStartupStep.kt:184-192](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/startup/MemoryMigrationStartupStep.kt:184), [F3-correzioni-report.md:116](D:/t3-worktrees/pampai/f12-3/docs/piano-4.0/F3-correzioni-report.md:116).
- **Il problema:** Quando la cassaforte si perde da sola con i segni `7` intatti in `SharedPreferences`, `migrateLocked` chiama `val probe = book.importLegacy(listOf(SENTINEL))` **prima** di cancellare i segni (`prefs.edit().remove(...).commit()`). Inside `AiMemoryBook.importLegacy` ([AiMemoryBook.kt:683,697-699](D:/t3-worktrees/pampai/f12-3/engine/engine-ai-memory/src/main/kotlin/dev/antigravity/fluidengine/ai/memory/AiMemoryBook.kt:683)), la riga vuota `SENTINEL` (`id = -1`) aggiunge `"room7:-1"` a `imported` e **esegue `commit` su disco**.
  - Se il processo muore tra la riga 185 e la riga 188 (o `prefs.commit()` torna `false`), sul disco restano **i segni `7` intatti** e il nuovo book vuoto **già marcato con `"room7:-1"`**.
  - All'avvio successivo `probe.alreadyImported` è `1`, quindi il controllo a riga 186 **non scatta più** e tutti i ricordi non dimenticati di Room restano nascosti per sempre.
  - L'affermazione nel report ([F3-correzioni-report.md:116](D:/t3-worktrees/pampai/f12-3/docs/piano-4.0/F3-correzioni-report.md:116): *«Fra il `commit` della sonda e la rimozione dei segni resta una finestra minima: un crash lì rifà il giro alla partenza successiva (idempotente)»*) è quindi **errata**.
- **Correzione attesa:** non usare una sonda che muta il book prima di rimuovere i segni. Poiché C6 tiene allineato `memories.forgotten = 1` e `aria_profile.status = 'FORGOTTEN'`, si può rilevare la perdita della cassaforte **in sola lettura** (es. `book.memories.value.isEmpty()` mentre `db.memories().listActiveForMigration()` o `aria_profile` `ACTIVE` hanno righe valide, oppure una firma/generazione del book confrontata in sola lettura), rimuovere prima i segni `7` in `prefs` e scrivere la sentinella solo durante il Passaggio A effettivo.

### M3 — Medio (C11, Opus P5) · `ChatViewModel.draftSource` resta volatile in memoria e si perde su morte del processo; `startVoice` non lo azzera

- **Dove:** [ChatViewModel.kt:217](D:/t3-worktrees/pampai/f12-3/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt:217), [ChatViewModel.kt:556-573](D:/t3-worktrees/pampai/f12-3/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt:556), [ChatComposer.kt:114](D:/t3-worktrees/pampai/f12-3/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatComposer.kt:114).
- **Il problema:**
  1. `ChatViewModel` non usa `SavedStateHandle` e `ComposerState.Saver` salva nel Bundle solo `text` (non la provenienza della bozza). Se arriva testo da «Condividi con Aria», il processo muore in background e Android ripristina l'Activity, `rememberSaveable` ripristina la bozza condivisa nel campo, mentre il nuovo `ChatViewModel` riparte con `draftSource = SOURCE_APP`: al tocco su Invia il testo condiviso parte come `"app"` e attiva il dopo-turno (esattamente lo scenario di Opus P5 richiesto in C11).
  2. `ChatViewModel.startVoice()` legge `val source = draftSource` e consuma gli allegati condivisi (`pendingAttachments`), ma non riporta mai `draftSource = SOURCE_APP`: il turno testuale successivo parte anch'esso come `"share"`.
- **Correzione attesa:** salvare la provenienza della bozza in `SavedStateHandle` (o insieme a `ComposerState.Saver`) e riportare `draftSource = SOURCE_APP` anche quando `startVoice` avvia davvero l'ascolto.

---

## Rilievi piccoli (non bloccanti da soli, da sistemare nel giro di fix)

- **P1 (C8 — outbox):** `AssistantEngine.replayOutboxOnce()` ([AssistantEngine.kt:294,1145-1157](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:1145)) viene chiamato **solo** all'invio di una nuova domanda (non all'avvio né aprendo la chat: dopo un crash tra `recordOutbox` e `appendMemoryNotices` la card manca finché l'utente non manda un altro messaggio), e `outboxReplayed.compareAndSet(false, true)` viene bruciato prima del `try` (un errore transitorio impedisce qualsiasi ritentativo per l'intero processo). Manca inoltre un test sull'outbox replay.
- **P2 (C3 — `readOnly` multi-archivio):** [MemoryRepository.kt:570-571](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/MemoryRepository.kt:570) chiama `v.journal.forgetAllPending(null)` invece di `v.journal.forgetAllPending(archiveOf(v))`: un `FORGET_ALL` pendente su un vecchio archivio messo da parte (mai rimosso cambiando archivio) nasconderebbe i ricordi in sola lettura anche sul nuovo archivio.
- **P3 (C1/C5 — doppia invocazione):** alla prima apertura della cassaforte da `MemoryMigrationStartupStep.migrateIfReady()` ([MemoryMigrationStartupStep.kt:150-155](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/startup/MemoryMigrationStartupStep.kt:150)), `migrateWith(book)` viene eseguito due volte (prima come preparatore in `vault.ensureOpen()`, poi subito dopo a riga 155).
- **P4 (C7 — `keepCached` dopo cambio ramo):** [AssistantEngine.kt:739-750](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:739) conserva `lastTurnSafe = prev?.lastTurnSafe == true` senza verificare `prev?.leafId == turn.historyLeafId`: se l'utente cambia ramo e il turno successivo fallisce, potrebbe ereditare `lastTurnSafe` dal ramo precedente.
- **P5 (C9 — overlay):** `SessionController` invoca `onSessionClosed` solo al cambio di `sessionConversationId` (quindi al prossimo `onShow` oltre i 2 minuti), non in `PampaiSession.onDestroy()` né se la persona nasconde l'overlay, dimentica un ricordo nell'app e apre quella stessa chat dal cassetto senza più riaprire l'overlay.
- **P6 (C2 — UI Profilo):** [ProfileRoute.kt:73](D:/t3-worktrees/pampai/f12-3/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/profile/ProfileRoute.kt:73) mostra anche i `ProfileItem` con `status == "PENDING"`, che in [ProfilePresentation.kt:42-47](D:/t3-worktrees/pampai/f12-3/feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/profile/ProfilePresentation.kt:42) cadono nell'`else` («Da aggiornare · non utilizzabile»). Inoltre `MemoryRepository.exclude` chiude le domande `pending` nel book ma lascia `PENDING` le corrispondenti righe in `aria_profile`.
- **P7 (C6 — `correct` con gemello deduplicato):** `MemoryRoomSync.corrected(id, text)` ([MemoryRoomSync.kt:45-48](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/memory/MemoryRoomSync.kt:45)) aggiorna solo `legacy-<id>` e non eventuali righe gemelle deduplicate in `memories` (in fallback sola lettura tornerebbe anche il testo vecchio).
- **P8 (Prove):** in `MemoryVaultFixTest.c5ArchiveSwitchSeparatesIds` la sezione `MemoryVault.sectionFor` non viene esercitata direttamente (il costruttore di prova ignora `archive`); in `MemoryAfterTurnAndD4Test.afterTurnBlockedOnAllGuardsAndExternalApp` i turni 1–6 non asseriscono ancora `res.answer != null` (a differenza delle nuove prove in `MemoryEngineFixTest`).
- **P9 (Nota UX engine, fuori dal diff):** dopo C12 (`MemoryViewModel.forgetFromApp` fa `forgetFromApp` + `setAppBlocked(true)`), `FluidMemoryPage` (in `engine/`, intatto) non ha una sezione separata per sbloccare un'app che non ha più ricordi nella pagina; da tenere presente nel prossimo giro lato engine.

---

## Tabella verifica C1–C14

| ID | Stato | Esito verifica |
|---|---|---|
| **C1** | **OK** | `guarded {}` in `MemoryMigrationStartupStep` ferma ogni `Throwable` non di cancellazione, pubblica `BLOCKED_WRITE_FAILED`, non scrive segni `7` e non fa fallire `DataStartup`. Prova `c1WriteFailDoesNotBlockStartup` reale e pertinente (nota minore P3: doppia esecuzione di `migrateWith` alla prima apertura). |
| **C2** | **NON OK** | Nascita `PENDING`, «No», «Dimentica», «Annulla» su nuovo fatto e `ResearchProfile.forget`/`correct` coperti. **Due buchi bloccanti**: **G1** (`excludedInResearch` scrive chiavi di chat in `aria_exclusions`, bloccando tutte le fonti ClasseViva/Fluidify) e **G2** (`undo` di `KindUpdated` non sincronizza `aria_profile`, `OutcomeUpdated` lascia `ACTIVE` il vecchio fatto, `correct` in Memoria non supera `USER_STATEMENT` in `aria_profile`). |
| **C3** | **PARZIALE** | Gara pubblicazione/revoca sotto `ResearchSources.withLiveGrants` ben fatta (nessun deadlock); D4 = B stretto senza `sessionBookSnapshot` ben fatto; coda durevole `MemoryJournal` su `Unreadable` + applicazione prima di `Ready` ben fatta. Resta **M1** (nessun controllo `aria_grants` in `memory.prompt`/`memoryFenced`, revoca persa su errore di scrittura a book `Ready`, `aria_profile` visibile dopo `forgetAll`/`forgetFromApp` in `Unreadable`, + P2 su `forgetAllPending(null)`). |
| **C4** | **OK** | `MemoriaElencoTool` esclude `looksSecret` con nota sintetica; `MemoryExtractorFactory.ExtractorShield` oscura ogni riga sensibile; `MemoryRepository.afterTurn` filtra `userText` e `previousAnswer` sensibili; `AiMemoryIndex.put` già escludeva i segreti dall'indice. Prove solide. |
| **C5** | **PARZIALE** | Difese controllate prima di `ensureOpen()` (0 aperture su `FRESH_START` con `setAside` o avviso aperto); `DatabaseRecovery.persistentHistory()` resiste a `dismissHistory()`; `MemoryVault.sectionFor` conforme a `FluidVault.requireName`; `retryOpen` atomico tramite preparatori; verifica per ID in Passaggio A; banner `blockedReason` in `MemoryRoute`. Resta **M2** (la sonda `SENTINEL` committa sul book vuoto prima di rimuovere i segni `7`: non idempotente su crash). |
| **C6** | **OK (con G2)** | Room-prima-del-book implementato correttamente su `forget`, `forgetAll`, `forgetAndExclude`, `exclude`, `forgetFromGrant`, `forgetFromApp`, `forgetKey`; `textKey` allineato byte-per-byte a `AiMemoryBook.sameText`; `correct` aggiorna `memories.text` su `legacy-<id>` (nota minore P7 sui gemelli). Il buco residuo su `undo` di `KindUpdated` ricade in **G2**. |
| **C7** | **OK** | `CachedConversation.lastTurnSafe` protegge `previousAnswer` contro turni privati, letture esterne (`MemoryProvenance`), allegati, `share` non confermato, lockscreen, app esterne, temporanee, `onlyProvided`, comandi rapidi e replay da Room. Prove sullo stesso ramo e dopo replay da Room solide (nota minore P4 su `keepCached`). |
| **C8** | **OK (con P1)** | `afterTurnRuns` tracciato per `(conversationId, messageId)`, cancellazione immediata su `forget` e `invalidateAfterTurn` (edit, regenerate, `selectVersion`), `MemoryExtractorGate` con `ConversationsRepository.isOnActivePath` prima dell'invio e dopo la risposta, `withContext(NonCancellable)` + `withContext(outer)` per non spezzare il commit. Prove deterministiche con `CompletableDeferred` solide. Resta **P1** su `replayOutboxOnce()`. |
| **C9** | **OK** | `sessionMemories` separato da `memoryConversations` e legato a `sessionGeneration` (sicuro anche contro race fra `closeSession` e fine turno); turno privato e ricerca preservano lo snapshot; `SessionController.onSessionClosed` collegato in `PampaiSession` via `SessionEntryPoint.engine()` pigro. (Nota minore P5 su `onDestroy`/passaggio all'app.) |
| **C10** | **OK** | `ChatViewModel.MemoryCards` sincronizza `memoryNoticesJson` contro `observeNotices()`, `observePending()` e `observeMemories()`, solo quando `memories != null && currentVaultProblem() == null`, preservando gli esiti terminali e chiudendo domande scadute/risposte e «Annulla» su ricordi dimenticati. |
| **C11** | **PARZIALE** | `MemoryProvenance.EXTERNAL_READERS` unifica tutti gli strumenti di lettura esterni/sensibili fra `RicordaTool` e `AssistantEngine`; `fromExternalApp` rifiutato in `RicordaTool` e `DimenticaTool`; `isShareUnconfirmed` non blocca più i turni successivi; lockscreen ricontrollato al lancio e in `beforeDispatch`; rimossi i `delay(150L)`. Resta **M3** (`draftSource` volatile su morte del processo + non azzerato in `startVoice`) e P8. |
| **C12** | **NON OK** | `includeExclusion` ↔ `reenable` bidirezionali corretti; `ResearchProfile.keepExclusion` + UI «Mantieni l'esclusione» in `ProfileRoute` ben realizzati; `forgetFromApp` + `setAppBlocked(true)` e blocco ricerca su app bloccata corretti. Bloccato da **G1** (`excludedInResearch` che rompe ClasseViva/Fluidify escludendo chiavi di chat). |
| **C13** | **OK** | Rimossi `readMemoryPrompt`, `readBookSnapshot` e ogni riferimento a `MockK`/`MockKException` da `src/main`; fixture aggiornate con `stubMemoryPrompt`; prova dedicata `c13NoMockkFallbackInEngine`. |
| **C14** | **OK** | `MemoryViewModel.appLabels` precalcolato e cacheato su `Dispatchers.IO`, lookup puro in memoria in `MemoryRoute`; rimosso il doppio `statusBarsPadding` spostando i banner sola lettura e `blockedReason` in fondo con `navigationBarsPadding`; `pending`/`autoSave`/`exclusions` nascosti in sola lettura. |

---

## Verifiche artefatti, schema e integrità

- **`engine/` intatto:** confermato (`git diff 73bb675..c1f98ff -- engine` vuoto; sottomodulo fermo a `610f78c5cb09c16f31b7b37354e10be2e1ff4a08`, working tree di `engine/` pulito).
- **Schema Room v8 intatto:** confermato (`PAMPAI_DB_VERSION = 8` in [PampaiDatabase.kt:438](D:/t3-worktrees/pampai/f12-3/core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/PampaiDatabase.kt:438); nessuna modifica a `schemas/` né alle entità; aggiunte solo due `@Query` in `DurableDao`).
- **Commit `310fecb`:** verificato con `git show --stat 310fecb` — tocca esclusivamente `MemoryFixUiTest.kt` (+8/−3), nessun codice di produzione cambiato dopo `e10fd8a` (03:24:53 UTC).
- **122 XML verificati direttamente** in `D:\pampai-build\f12-3\<modulo>\test-results\testDebugUnitTest\`:

| Modulo | XML | Test | Falliti | Errori | Saltati | Nodi `<failure>`/`<error>`/`<skipped>` | Timestamp interni UTC |
|---|---:|---:|---:|---:|---:|---:|---|
| `:core-assistant` | 86 | 585 | 0 | 0 | 0 | 0 | `04:01:39.996Z` – `04:03:01.082Z` |
| `:feature-assistant` | 27 | 135 | 0 | 0 | 0 | 0 | `04:01:52.498Z` – `04:03:43.246Z` |
| `:app` | 9 | 70 | 0 | 0 | 0 | 0 | `04:03:06.084Z` – `04:03:18.300Z` |
| **Totale** | **122** | **790** | **0** | **0** | **0** | **0** | 7 dicembre 2026 (dopo `310fecb` delle `04:01:00Z`) |

  Confermate le suite del giro: `MemoryVaultFixTest` 12/12, `ResearchMemoryFixTest` 13/13, `MemoryEngineFixTest` 20/20, `MemoryFixUiTest` 9/9, `MemoryAfterTurnAndD4Test` 9/9, `MemoryDefensesTest` 5/5, `ProfileViewModelTest` 16/16, `SessionCloseTest` 1/1.

- **APK e firme (`apksigner verify --verbose --print-certs`, build-tools `37.0.0`):**

| APK | Dimensione | Timestamp UTC | SHA-256 | Esito `apksigner` |
|---|---:|---|---|---|
| `D:\pampai-build\f12-3\app\outputs\apk\debug\app-debug.apk` | 125 153 190 B | `2026-12-07T03:54:23Z` | `58abd912d42209a0dd1af033bb5b8c2e6757001105cfb66369f1169af321b21e` | **Verifies**, schema v3, 1 firmatario, exit 0 |
| `D:\pampai-build\f12-3\app\outputs\apk\prova\app-prova.apk` | 17 623 588 B | `2026-12-07T04:00:33Z` | `5dae26aa89c3f19c789f75ce570b9ac99f32f78b0f4855458e41ff4de586624f` | **Verifies**, schema v3, 1 firmatario, exit 0 |

  Entrambi firmati con lo stesso certificato (`CN=Pampa, O=PampaStore, C=IT`, RSA 2048, SHA-256 `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`), successivi all'ultimo commit di codice `e10fd8a` (`03:24:53Z`). Presente anche il manifest unito release (`processReleaseMainManifest/AndroidManifest.xml`, 17 771 B).

---

## Conclusione

**NON SI UNISCE.** Serve un micro-giro mirato su **G1** (filtro in `MemoryRoomSync.excludedInResearch` per non bloccare ClasseViva/Fluidify sulle esclusioni di chat), **G2** (coerenza `aria_profile` ↔ book su `OutcomeUpdated`, `undo` di aggiornamento e `correct` di `USER_STATEMENT`, idealmente togliendo del tutto `aria_profile` come sorgente parallela di fatti assenti dal book quando la cassaforte è pronta) e i tre medi **M1** (controllo `aria_grants` in prompt/fence + journal su errore scrittura revoca), **M2** (rilevamento perdita cassaforte non mutante prima di rimuovere i segni `7`) e **M3** (`draftSource` in stato salvato + reset in `startVoice`), con relative prove rosse → verdi.
