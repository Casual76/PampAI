# Brief · F12.pampai.19 · Le conversazioni di ClasseViva in «Dalle app» (`assist_import`, P-04)

> Sopra [brief-comune.md](brief-comune.md) e [piano.md](piano.md) (§ 5 F12.pampai.19, § 7 P-04).
> Dipendenze consegnate su `main`: `F12.pampai.4b` (`assist_chats`, `assist_chat_turns`, Room v11), `F12.pampai.4c` (chat di testo v5, Room v12), Fluid Engine R35 (`5616b73c29e1872aaee6a30436ce9ab4d1bf52db`, consegna completa di **P-04**: `AiAssistChatImporter`, `AiAssistImportThread`, `AiAssistImportTurn`, `AiAssistImportProtocol`, `AiAssistImportInbox`, `AiAssistHost.importChats`, `AiAssistHostProvider.chatImporter`, `AiAssistClient.importChats`, `AiAssistPolicy.ScopeImport` già attivo per `dev.antigravity.classevivaexpressive`).

---

## 1. Obiettivo

Permettere a **ClasseViva Expressive** (e a qualsiasi altra app autorizzata con `AiAssistPolicy.ScopeImport` nella tabella dell'engine) di migrare in PampAI le proprie conversazioni storiche tramite il contratto `assist_import` (P-04), in modo che:

1. PampAI annunci la capacità `assist_import` (`import: { version: 1 }`) nella negoziazione `negotiate` di `PampaiAssistHost`;
2. l'identità e i permessi vengano **esclusivamente** dal chiamante verificato dal sistema (`Binder.getCallingUid()` -> `AiAssistCallerGate` -> `AiAssistPolicy.ScopeImport` e `!blocked`), mai dal payload JSON;
3. ogni filo venga salvato in modo **atomico e durevole** (Room **v13**) solo quando l'intero filo è stato ricomposto e verificato con SHA-256 da `AiAssistImportInbox`, confermando **filo per filo** (`Imported` / `AlreadyImported`) solo dopo il commit effettivo; in caso di conflitto (`Conflict`) o errore/avvio non pronto (`Incomplete` / `save_failed`), il filo non viene confermato e l'app sorgente conserva la propria copia;
4. le conversazioni importate compaiano subito in **«Dalle app»** raggruppate sotto l'app sorgente, siano apribili in `AssistFileChatRoute` (senza alcun riferimento a file), possano essere **continuate con Aria in PampAI** (preservando la storia importata anche su turni non accoppiati), e rispondano correttamente a tutte le operazioni di pulizia e revoca (elimina singola chat, «Togli app» / «Togli la cronologia», «Dimentica l'app», «Svuota tutto»).

---

## 2. Vincoli inviolabili e proprietà dei file

- **Immutabili**: non toccare `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, né gli schemi Room storici `7.json`..`12.json`.
- **Nessuna modifica a `AndroidManifest.xml`**: `ASSIST_HOST` resta `5` (`assist_import` è una capacità negoziata dentro `negotiate`, indipendente dalla versione di protocollo delle domande in diretta).
- **Schema Room proprietario di `.19`**: bumping `PAMPAI_DB_VERSION` da `12` a **`13`** con `AutoMigration(from = 12, to = 13)` puramente additiva (`assist_imported_threads`), export di `13.json`.
- **PA-22 (avvio dati fail-closed)**: né la costruzione di `PampaiAssistHosting`, né `PampaiAssistHost.chatImporter()` / `METHOD_NEGOTIATE`, né il costruttore `@Inject` di `PampaiAssistChatImporter` possono aprire `PampaiDatabase` o iniettare un DAO/DB eager. Se `saveComplete` viene chiamato prima che `DataStartup.usable` sia vero (dopo la breve attesa `WAIT_MILLIS` di `AssistChatStore`) o su avvio fallito, lancia eccezione -> `AiAssistImportInbox` risponde `Incomplete` (`reason = "save_failed"`), mai confermato.
- **SEC-35**: mai loggare `externalId`, `chatId`, `title`, `turnsJson`, testo dei turni o messaggi di eccezione con dettagli utente/DB. Ogni nuova `@Entity` e classe helper sovrascrive `toString()` con soli metadati neutri.
- **Nomi dei metodi `@Test` nuovi**: tutti strettamente **< 50 caratteri** (evita `FileNotFoundException` su Windows per i file XML JUnit).

---

## 3. Specifiche tecniche

### A. Database Room v12 → v13 (`core-assistant`)

1. **Nuova entità `AssistImportedThreadEntity`** (in `core-assistant/.../db/AssistImportedThreads.kt` o in `AssistChats.kt` — preferibilmente file dedicato `AssistImportedThreads.kt` nel package `dev.pampa.pampai.core.assistant.db` per chiarezza, accanto a `DictationReceipts.kt`):
   - `@Entity(tableName = "assist_imported_threads", primaryKeys = ["owner", "externalId"], foreignKeys = [ForeignKey(entity = AssistChatEntity::class, parentColumns = ["chatId"], childColumns = ["chatId"], onDelete = ForeignKey.CASCADE)], indices = [Index(value = ["chatId"], unique = true)])`
   - Campi:
     - `val owner: String` (pacchetto verificato dal sistema)
     - `val externalId: String` (ID stabile del filo nell'app sorgente)
     - `val chatId: String` (chiave esterna unica su `assist_chats.chatId`, `ON DELETE CASCADE`)
     - `val title: String` (titolo normalizzato esattamente come ricevuto da `AiAssistImportThread.title`, può essere `""`)
     - `val createdAtMillis: Long`
     - `val updatedAtMillis: Long`
     - `val turnsJson: String` (array JSON canonico di `AiAssistImportTurn` con tutti i campi esatti: `role`, `text`, `timestampMillis`, `requestId?`, `outcome?`, per confronto fedele al bit su idempotenza/prefissi/conflitti)
   - `override fun toString(): String = "AssistImportedThreadEntity(createdAt=$createdAtMillis, updatedAt=$updatedAtMillis)"` (SEC-35).
2. **Nuovo DAO `AssistImportedThreadDao`** (esposto su `PampaiDatabase.assistImportedThreads()`):
   - `get(owner: String, externalId: String): AssistImportedThreadEntity?`
   - `byChatId(chatId: String): AssistImportedThreadEntity?`
   - `byOwner(owner: String): List<AssistImportedThreadEntity>`
   - `@Upsert suspend fun upsert(entity: AssistImportedThreadEntity)`
   - `delete(owner: String, externalId: String)`
   - `deleteByChatId(chatId: String)`
3. **`PampaiDatabase`**:
   - `PAMPAI_DB_VERSION = 13`
   - Aggiungere `androidx.room.AutoMigration(from = 12, to = 13)` a `autoMigrations`
   - Aggiungere `AssistImportedThreadEntity::class` a `entities`
   - Aggiungere `abstract fun assistImportedThreads(): AssistImportedThreadDao`
   - Aggiornare `MigrationsTest.kt` (`12 to 13`) e generare `schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/13.json`.
   - `7.json`..`12.json` restano immutati (verificato con SHA-256 in `Migration12To13Test`).

### B. `PampaiAssistChatImporter` e guardia revoche (`core-assistant`)

Creare `dev.pampa.pampai.core.assistant.assist.imports.PampaiAssistChatImporter` (`@Singleton`, implementa `AiAssistChatImporter`):

1. **Dipendenze PA-22**: inietta `AssistChatStore` (che tiene `dagger.Lazy<PampaiDatabase>` e `DataStartup`) — nessun `PampaiDatabase` o DAO nel costruttore `@Inject`.
2. **Transazione atomica sotto lucchetto di scrittura**:
   - Aggiungere su `AssistChatStore` un metodo `internal fun <T> runImportWrite(owner: String, block: suspend (PampaiDatabase) -> T): T` che:
     - verifica `ensureUsable()` (lancia `IllegalStateException("dati non pronti")` se DataStartup non è usabile);
     - prende `synchronized(this)` (lo stesso lucchetto di `put`, `appendTurn`, `deleteChatRow`, `beginOwnerRevoke`, `endOwnerRevoke`, `advanceOwnerGeneration`, `advanceAllGeneration`);
     - controlla sotto `guardLock` che NON siano in corso né revoca (`revoking[owner] > 0`) né cancellazione cronologia dell'app o globale (`clearingOwner[owner] > 0 || clearingAll > 0`) — se in corso, lancia `IllegalStateException("revoca o cancellazione in corso")` così `AiAssistImportInbox` risponde `Incomplete` (`save_failed`) senza mai confermare un filo che verrebbe cancellato un istante dopo;
     - **non** controlla `gates[owner]` (a differenza di `put`, perché `AiAssistHost.importChats` ammette `ScopeImport` purché `!blocked(owner)` — cioè anche quando il consenso è `None` dopo «Dimentica l'app»);
     - esegue `runBlocking(io) { database().withTransaction { block(database()) } }`.
   - In `AssistChatStore`: aggiungere contatori `clearingOwner` / `clearingAll` (metodi `beginOwnerClear`/`endOwnerClear` e `beginAllClear`/`endAllClear`) usati in `try/finally` dentro `AssistChatRepository.deleteAppChats` e `deleteAllChats`.
   - In `AssistRevocationCoordinator.forgetApp`: estendere il `try/finally` di `onBeginForgetChats`/`onEndForgetChats` fino a coprire anche `onForgetChats(packageName)` (oppure lasciare la protezione coperta anche da `clearingOwner` + `revoking` senza finestre scoperte tra `assistHost.forget` e `deleteAppChats`). Verificare che tutti i test di revoca esistenti restino 100% verdi!
   - In `AssistChatStore.removeChat(chatId)`: dentro la stessa transazione di `deleteTurns(chatId)` + `delete(chatId)`, chiamare esplicitamente anche `database().assistImportedThreads().deleteByChatId(chatId)` (difesa in profondità in aggiunta a `ON DELETE CASCADE`).
3. **Semantica di `saveComplete(callerPackage: String, thread: AiAssistImportThread): AiAssistImportSave`**:
   - Richiede `thread.turns.isNotEmpty()` e `thread.externalId.isNotBlank()` (se violati, lancia `IllegalArgumentException` -> mai confermato).
   - Legge `existing = importedDao.get(callerPackage, thread.externalId)` e `existingChat = existing?.let { chatDao.get(it.chatId) }`.
   - **Caso 1 — Nuovo filo (`existing == null || existingChat == null`)**:
     - Genera `chatId = UUID.randomUUID().toString()`.
     - Accoppia i turni con `pairImportTurns(chatId, thread.turns)` (vedi sotto).
     - Inserisce `AssistChatEntity`:
       - `chatId`, `owner = callerPackage`, `ready = true`, `createdAtMillis = thread.createdAtMillis`, `text = true`, `untrusted = false`, `sourceKind = ASSIST_SOURCE_IMPORT`,
       - `title = thread.title.takeIf { it.isNotBlank() }`,
       - `toolsEnabled = false` (spenti di serie, come tutte le chat da altre app!),
       - `questions = paired.size`,
       - `lastAtMillis = thread.updatedAtMillis`,
       - `lastQuestion = AiAssistRedaction.scrub(paired.last().question)`,
       - `lastAnswer = AiAssistRedaction.scrub(paired.last().answer)`,
       - `lastOutcome = paired.last().outcome`,
       - `lastRequestId = paired.last().requestId`.
     - Inserisce tutti i `paired` in `assist_chat_turns` (`seq = 1..paired.size`, `origin = AiAssistChatTurn.OriginApp`, `untrusted = false`, `fence = null`, inserimento diretto `insertTurn` **senza** deduplicazione su `requestId` o contenuto: due turni identici in posizioni diverse restano due turni distinti!).
     - Inserisce `AssistImportedThreadEntity(callerPackage, thread.externalId, chatId, thread.title, thread.createdAtMillis, thread.updatedAtMillis, encodeTurns(thread.turns))`.
     - Restituisce `AiAssistImportSave.Imported`.
   - **Caso 2 — Filo già presente (`existing != null && existingChat != null`)**:
     - Decodifica `existingTurns = decodeTurns(existing.turnsJson)` (se JSON corrotto/illeggibile, lancia `IllegalStateException` -> `Incomplete`/`save_failed`, mai perdita silenziosa).
     - Costruisce `existingThread = AiAssistImportThread(existing.externalId, existing.title, existing.createdAtMillis, existing.updatedAtMillis, existingTurns)`.
     - Verifica se l'utente ha già continuato la chat in PampAI: `hasLocalPampaiTurns = chatDao.turns(existing.chatId).any { it.origin == AiAssistChatTurn.OriginPampai }`.
     - Calcola `alreadyCovered`:
       ```kotlin
       existingThread.createdAtMillis == thread.createdAtMillis &&
         existingThread.title == thread.title &&
         existingThread.updatedAtMillis >= thread.updatedAtMillis &&
         existingThread.turns.startsWith(thread.turns)
       ```
     - Calcola `canReplace` (identico a `InMemoryAiAssistChatImporter` dell'engine):
       ```kotlin
       thread.createdAtMillis == existingThread.createdAtMillis &&
         thread.turns.size >= existingThread.turns.size && (
           thread.updatedAtMillis > existingThread.updatedAtMillis || (
             thread.updatedAtMillis == existingThread.updatedAtMillis &&
               thread.turns.size > existingThread.turns.size &&
               thread.title == existingThread.title &&
               thread.turns.startsWith(existingThread.turns)
           )
         )
       ```
     - **Decisione**:
       - Se `canReplace && !hasLocalPampaiTurns`: sostituisce i turni (`deleteTurns(chatId)` + inserisce `paired`), aggiorna `AssistChatEntity` via `@Upsert` **conservando** `chatId`, `toolsEnabled`, `selectedProvider`, `selectedModel`, `untrusted` e aggiornando `title`, `questions`, `lastAtMillis`, `lastQuestion`, `lastAnswer`, `lastOutcome`, `lastRequestId`, e fa `@Upsert` di `AssistImportedThreadEntity`. Restituisce `AiAssistImportSave.Imported`.
       - Altrimenti se `alreadyCovered`: non modifica nulla (conserva anche eventuali turni `OriginPampai`!) e restituisce `AiAssistImportSave.AlreadyImported`.
       - Altrimenti (incluse le modifiche incompatibili quando `hasLocalPampaiTurns == true`, `createdAtMillis` diverso, versione stantia con turni divergenti o più corta con `updatedAtMillis` più nuovo): non modifica nulla e restituisce `AiAssistImportSave.Conflict`.
4. **Accoppiamento turni `pairImportTurns(chatId, turns)` e normalizzazione `outcome`**:
   - Consecutivi `(User, Assistant)` -> un solo `AssistChatTurnEntity(question = u.text, answer = a.text, createdAtMillis = maxOf(u.timestampMillis, a.timestampMillis), outcome = normalizeImportOutcome(a.outcome ?: u.outcome), requestId = a.requestId ?: u.requestId, origin = OriginApp)`.
   - `User` non seguito da `Assistant` (ultimo turno, o `User` consecutivo) -> `AssistChatTurnEntity(question = u.text, answer = "", createdAtMillis = u.timestampMillis, outcome = normalizeImportOutcome(u.outcome), requestId = u.requestId, origin = OriginApp)`.
   - `Assistant` non preceduto da `User` (primo turno, o `Assistant` consecutivo) -> `AssistChatTurnEntity(question = "", answer = a.text, createdAtMillis = a.timestampMillis, outcome = normalizeImportOutcome(a.outcome), requestId = a.requestId, origin = OriginApp)`.
   - `normalizeImportOutcome(raw: String?)`:
     - `null`, blank, o in `setOf("done", "ok", "completed", "success")` (case-insensitive) -> `AiAssistHistoryEntry.OutcomeDone` (`"done"`). (Cruciale: `F8p148ImportTest` usa `"ok"`, mentre `AssistExecutor.textChatPlan` filtra `outcome == "done"` e `AssistFileChatRoute` mostra etichetta errore per tutto ciò che è `!= "done"`!)
     - Altri valori -> `raw.trim().lowercase(Locale.ROOT)` (così `"timeout"`, `"cancelled"`, `"failed"`, `"error"` restano etichettati correttamente).
   - `turnsJson` in `assist_imported_threads` salva sempre i valori **grezzi e integrali** di `AiAssistImportTurn` (`role`, `text`, `timestampMillis`, `requestId`, `outcome` verbatim), così l'idempotenza e il confronto `startsWith` sono 100% fedeli al contratto dell'engine.
5. **Continuazione in PampAI con turni non accoppiati (`AssistExecutor.kt`)**:
   - In `AssistExecutor.TextChatPlan.toConversation`:
     - Se `t.question.isBlank() && t.answer.isBlank()`: salta.
     - Se `t.question.isNotBlank() && t.answer.isNotBlank()`: comportamento invariato (`Exchange(question, t.answer, ...)` con `messages = emptyList()`).
     - Se solo `t.question.isNotBlank()` (`t.answer.isBlank()`): `Exchange(question, "", emptyList(), providerId, t.createdAtMillis, messages = listOf(Message.User(question)), fence = ...)`.
     - Se solo `t.answer.isNotBlank()` (`t.question.isBlank()`): `Exchange("", t.answer, emptyList(), providerId, t.createdAtMillis, messages = listOf(Message.Assistant(text = t.answer)), fence = ...)`.
     - Così `HistoryCompactor.replay` non emette mai `Message.User("")` né `Message.Assistant("")` verso il modello quando si continua in PampAI una chat importata con turni orfani!

### C. Collegamento provider / applicazione (`core-assistant` + `app`)

1. **`PampaiAssistHosting`**:
   - Aggiungere `importer: dagger.Lazy<PampaiAssistChatImporter>` nel costruttore `@Inject` (e `importer: (() -> AiAssistChatImporter)? = null` nel costruttore `internal` con default `null` per non rompere test esistenti).
   - Esporre `val chatImporter: AiAssistChatImporter?` via `lazy { importer?.invoke() }` (PA-22: non apre Room!).
2. **`AssistHostSource`**:
   - Aggiungere `fun assistChatImporter(): AiAssistChatImporter? = null`.
3. **`PampaiApplication`**:
   - Implementare `override fun assistChatImporter(): AiAssistChatImporter? = assistHosting.chatImporter`.
4. **`PampaiAssistHost`**:
   - Implementare `override fun chatImporter(): AiAssistChatImporter? = source.assistChatImporter()`.
5. **`DataStartupWiringTest`**:
   - Aggiungere `AssistImportedThreadDao::class.java` a `forbidden` e `PampaiAssistChatImporter::class.java` a `checked` in `assistHostPartsDoNotOpenDb()`.

### D. UI «Dalle app» e schermata chat (`feature-assistant`)

1. **`AssistFileChatModels.kt`**:
   - Aggiungere `val isImported: Boolean = false` a `FromAppsFileChat` e `AssistFileChatUi` (`chat.sourceKind == ASSIST_SOURCE_IMPORT`).
   - In `AssistChatEntity.textTitle()`: se `title` è non-blank lo usa; altrimenti `AssistChatTitle.derive(lastQuestion)`; altrimenti se `sourceKind == ASSIST_SOURCE_IMPORT` -> `"Chat importata"` (altrimenti `"Chat di testo"`).
   - Nota su fallback titolo per chat importate senza `title` il cui ultimo turno è un `Assistant` orfano: in `PampaiAssistChatImporter`, se `thread.title.isBlank()`, lascia `AssistChatEntity.title = null` solo se nessun turno utente ha testo, oppure deriva il titolo dal primo turno `User` con `AssistChatTitle.derive(...)` (mentre `AssistImportedThreadEntity.title` resta sempre `thread.title` verbatim `""`!).
2. **`FromAppsRoute.kt`**:
   - Contare separatamente `importedChatsCount = groups.sumOf { g -> g.chats.count { it.isImported } }` e `textChatsCount = groups.sumOf { g -> g.chats.count { it.isText && !it.isImported } }` (e lo stesso per gruppo e nei dialoghi di conferma `fromAppsWhat(entries, chats, textChats = 0, importedChats = 0)`):
     - Sottotitolo / riga gruppo: `"1 chat importata"` / `"$it chat importate"`.
     - `FromAppsFileChatCard`: per `chat.isImported`, riga meta `"Chat importata · $questions"` (mai «file»!).
     - Dialoghi di conferma elimina singola / elimina app / svuota tutto: mai parlare di file se ci sono solo chat importate/di testo.
3. **`AssistFileChatRoute.kt`**:
   - Sottotitolo `FluidScreen`:
     - `state.isImported` -> `"Chat importata · ${state.appLabel}"`
     - `state.isText` -> `"Chat · ${state.appLabel}"`
     - altrimenti -> `"Chat dei file · ${state.appLabel}"`
   - Avviso strumenti (`FluidAssistToolsNotice`): poiché `state.isText == true`, usa già il testo bilingue di `.4c` senza menzione di file, con strumenti spenti di serie.
   - `AssistFileChatTurnCard`: mostrare `Text(turn.question, ...)` **solo se `turn.question.isNotBlank()`**, così eventuali turni `Assistant` non accoppiati si leggono puliti senza riga vuota sopra la risposta.

---

## 4. Condizioni d'uscita e prove obbligatorie

Tutte le prove vanno eseguite e portate a verde (`--rerun`, 3 moduli: `:core-assistant`, `:feature-assistant`, `:app`), con tutti i nuovi nomi `@Test` **< 50 caratteri**:

1. **`Migration12To13Test`** (`:core-assistant`, Robolectric SDK 35):
   - Migrazione reale `12 -> 13` da `12.json` con righe inventate realistiche in `conversations`, `messages`, `assist_history`, `assist_chats`, `assist_chat_turns`, `assist_pending_deletes`, `usage_events`, `dictation_receipts`: tutto sopravvive intatto.
   - Nuova tabella `assist_imported_threads` vuota, PK `(owner, externalId)`, indice unico `index_assist_imported_threads_chatId`, `ON DELETE CASCADE` verificato cancellando la riga di `assist_chats`, `@Upsert` via Room DAO verificato.
   - `PAMPAI_DB_VERSION == 13`, `13.json` esportato, e `7.json`..`12.json` byte-for-byte immutati (identityHash + SHA-256).
2. **`MigrationsTest`** (`:core-assistant`): aggiornato per arrivare a `12 to 13`.
3. **`AssistChatImportEndToEndTest`** (`:core-assistant`, Robolectric SDK 35, Room WAL reale + `AiAssistHost` reale + `AiAssistClient.importChats` reale tramite trasporto JSON identico al provider):
   - `negotiate` con `PampaiAssistChatImporter` annuncia `assist_import` e `import.version == 1`.
   - Import singolo e batch multi-filo da ClasseViva (`dev.antigravity.classevivaexpressive`): `confirmedIds` filo per filo, righe in `assist_chats` (`sourceKind = assist_import`, `text = true`, `ready = true`, `toolsEnabled = false`, `untrusted = false`), `assist_chat_turns` e `assist_imported_threads` (con `outcome = "ok"` normalizzato a `"done"` in `assist_chat_turns` e conservato `"ok"` in `turnsJson`).
   - Idempotenza: re-invio identico e risposta persa dopo commit -> `AlreadyImported`, zero duplicazione turni, `confirmedIds` confermato.
   - Aggiornamento lecito: estensione turni (stesso `updatedAtMillis` con più turni prefisso) e correzione con `updatedAtMillis` maggiore -> `Imported`, turni aggiornati, `toolsEnabled` preservato, stesso `chatId`; vecchio prefisso dopo aggiornamento -> `AlreadyImported`.
   - Conflitti: `createdAtMillis` diverso, versione stantia con turni divergenti, filo più corto con `updatedAtMillis` maggiore -> `Rejected` (`reason = "conflict"`), `confirmedIds` vuoto, dati esistenti intatti.
   - Protezione turni PampAI: dopo che l'utente continua la chat importata in PampAI (`OriginPampai`), re-invio identico -> `AlreadyImported` (turni PampAI intatti!), mentre un aggiornamento che sostituirebbe i turni -> `Rejected` (`conflict`), turni PampAI intatti!
   - Multi-chunk (> 256 KB, `turns = 136`, caratteri Unicode/emoji/newline/virgolette) e manomissione SHA-256 / gap chunk -> il filo valido passa intero, quello manomesso/incompleto non è confermato e non lascia righe parziali.
   - Turni duplicati identici, `User` consecutivo/orfano, `Assistant` orfano in testa o in coda -> tutti conservati nell'ordine esatto, e `Continua in PampAI` (`AssistFileChatService.ask` + `AssistExecutor`) invia la storia al modello senza `Message.User("")` né `Message.Assistant("")` e salva il nuovo turno `OriginPampai`.
   - Isolamento namespace per chiamante verificato: campi `callerPackage`/`packageName` falsificati nel JSON ignorati; stessa `externalId` da due app diverse (con `ScopeImport`) crea due chat isolate; app senza `ScopeImport` (es. tastiera o estranea) o bloccata (`Denied`) -> `not_authorized`, zero righe scritte.
   - Concorrenza parallela sullo stesso `(owner, externalId)` da più thread -> una sola chat creata, nessuna eccezione/duplicato, esito coerente (`Imported` + `AlreadyImported`).
   - Fallimento DB / PA-22 (`ready = false`): `saveComplete` fallisce -> `Incomplete` (`reason = "save_failed"`), zero conferma, nessuna fuga di dettagli eccezione nel JSON (SEC-35), altri fili del batch preservati.
   - Guardia revoche e pulizia: durante `beginOwnerRevoke` / `beginOwnerClear` / `beginAllClear`, l'import restituisce `Incomplete` (`save_failed`) senza confermare; dopo `deleteChat`, `clearAppHistory` («Togli app»), `forgetApp` («Dimentica l'app») e `deleteAllChats` («Svuota tutto»), scompaiono `assist_chats`, `assist_chat_turns` e `assist_imported_threads` (e le chat normali di PampAI restano intatte!), e un import successivo crea una chat pulita.
4. **`PampaiAssistHostTest`** + **`DataStartupWiringTest`** (`:app`, Robolectric SDK 35):
   - Passaggio reale da `PampaiAssistHost.call(METHOD_NEGOTIATE)` e `PampaiAssistHost.call(METHOD_IMPORT)` con `AssistHostSource.assistChatImporter()`: firma errata -> `SecurityException`, `negotiate` annuncia `import.version == 1`, ClasseViva importa e riceve `imported`/`already_imported`, app senza `ScopeImport` -> `not_authorized`.
   - `DataStartupWiringTest.assistHostPartsDoNotOpenDb()` controlla `PampaiAssistChatImporter` e `AssistImportedThreadDao` (PA-22).
5. **`AssistImportUiTest`** (`:feature-assistant`, Robolectric SDK 35 Compose):
   - In `FromAppsScreen`: chat importata di ClasseViva mostra titolo, `"Chat importata · N domande"`, conteggio `"1 chat importata"`, **zero** menzioni di «file» nella card e nei dialoghi di conferma; tocco apre la chat; elimina funziona.
   - In `AssistFileChatScreen`: sottotitolo `"Chat importata · ClasseViva Expressive"`, avviso strumenti senza menzione di «file» con strumenti spenti di serie, turno `Assistant` orfano renderizzato senza riga domanda vuota, nessun componente file (`FluidAssistFileDisclosure`, `FluidAssistPagesPill`, `FluidAssistFileModelSwitch`), turno normale e turno `OriginPampai` leggibili.

---

## 5. Verifica sul dispositivo (Tab S9)

Dopo review indipendente (`SI UNISCE`) e build firmate `debug` + `prova` R8 (`-Ppampai.buildRoot=D:/pampai-build/f12-19`), prenotare il Tab S9 con `[Fluid engine v4]` e verificare con GPT-6.2 Sol `xhigh`:
- Migrazione in-place **v12 → v13** (installando prima il baseline v12 `D:\pampai-build\f12-4c\app\outputs\apk\debug\app-debug.apk`, poi aggiornamento in-place con `f12-19` `debug`, verificando backup `pampai.db.v12-backup`, tabella `assist_imported_threads` + `PRAGMA integrity_check = ok`, righe v12 intatte).
- Seed di una chat importata realistica di ClasseViva (`sourceKind = assist_import`, `assist_imported_threads` + `assist_chats` + `assist_chat_turns` incluso un turno `Assistant` orfano) e verifica visiva con screenshot in «Dalle app» e dentro `AssistFileChatRoute` (zero riferimenti a file, toggle strumenti ON/OFF persistito su SQLite, elimina chat che rimuove a cascata `assist_chats`, `assist_chat_turns` e `assist_imported_threads`).
- Smoke `prova` R8 + cleanup completo (`uninstall dev.pampa.pampai.debug`, `dev.pampa.pampai` intatto, `device_close(shutdown=false)`).
