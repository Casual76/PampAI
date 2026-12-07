# Brief di implementazione · F12.pampai.4b («File e chat · Archive»)

- **Sottofase:** `F12.pampai.4b` (Onda 2, protocollo 4 del ponte `engine-ai-bridge`)
- **Base:** `main` dopo il merge di `F12.pampai.4a2` (`b529202`, schema Room **v10**, Fluid Engine **R34** `31ca700`)
- **Ramo di lavoro:** `f12/4b-file-chat` (creato da `origin/main` sul checkout Linux VM `/home/builder/PampAI`)
- **Regole comuni obbligatorie:** leggi e rispetta `docs/piano-4.0/brief-comune.md` e `docs/piano-4.0/piano.md` (§ `F12.pampai.4b`).
- **Divieti assoluti:**
  - NON modificare mai `engine/` né `engine.properties` (`git diff origin/main -- engine engine.properties` deve restare vuoto; `engine/` fermo a `31ca700`).
  - NON modificare mai `7.json`, `8.json`, `9.json`, `10.json` (byte-identici a `origin/main`).
  - NON leggere/stampare/loggare mai `local.properties` né chiavi vere; mai loggare nomi di file, `chatId`, percorsi o testi utente (SEC-35).
  - Tutte le build Gradle devono passare da **`gradle-slots`** (mai `./gradlew` diretto), **una sola build alla volta**, `--max-workers=2` (anti-OOM sulla VM 31 GiB) e `--rerun` dopo ogni task di test.
  - Tutti i nomi dei metodi di test `< 50` caratteri (compatibilità percorsi Windows).
  - Approccio **TDD obbligatorio**: scrivi e verifica rosse le prove principali prima di implementare, committando i passi in modo pulito.

---

## Obiettivo della sottofase

Portare PampAI al **protocollo 4** (`ASSIST_HOST = 4`) collegando `AiAssistHost(..., files = AiAssistFileHost(...))` per supportare le chat con file da Archive (e le app con ambito `file`), la conservazione sicura e la pulizia a 30 giorni delle copie, «Continua in PampAI» con gli strumenti spenti di serie e i componenti 4.0 dell'engine (`FluidAssistFile*`), e la tabella `assist_chats` progettata già in vista di `.4c` (chat di testo, protocollo 5) e `.19` (import ClasseViva).

---

## Requisiti dettagliati

### 1. Schema Room v10 → v11 (solo aggiunte, `AutoMigration(from = 10, to = 11)`)
- Alza `PAMPAI_DB_VERSION = 11` in `PampaiDatabase.kt`, aggiungi `AutoMigration(from = 10, to = 11)` e genera `11.json` (senza toccare `7..10.json`).
- **Nuove entità e DAO** (es. `core-assistant/.../db/AssistChats.kt`):
  1. **`assist_chats` (`AssistChatEntity`):** mappa fedelmente `AiAssistChatRecord` più i metadati necessari a PampAI (`.4b`, `.4c`, `.19`):
     - `chatId` (PK), `owner` (indicizzato), `ready`, `createdAtMillis`, `text` (`Boolean`), `untrusted` (`Boolean`), `sourceKind` (`"assist_file"` / `"assist_text"` / `"assist_import"`, default `"assist_file"`), `title: String?` (opzionale), `toolsEnabled: Boolean` (default `false` — sempre spenti di serie!), `selectedProvider: String?`, `selectedModel: String?`;
     - campi del file (`filePath`, `fileName`, `fileType`, `fileForm`, `fileMime`, `fileBytes`, `fileSha256`, `filePageFrom`, `filePageTo`, `filePageOf`, `fileChars`, `fileUntilMillis`, `fileRemovedAtMillis`);
     - `questions`, `lastAtMillis`, `lastQuestion`, `lastAnswer`, `lastOutcome`, `fileTokens`.
  2. **`assist_chat_turns` (`AssistChatTurnEntity`):** cronologia completa degli scambi della chat (l'engine conserva solo `last`):
     - `id` (PK autoincrement), `chatId` (FK `assist_chats(chatId)` `ON DELETE CASCADE`, indicizzato), `seq`, `createdAtMillis`, `origin` (`AiAssistChatTurn.OriginApp` = `"app"` oppure `AiAssistChatTurn.OriginPampai` = `"pampai"`), `question`, `answer`, `outcome`, `untrusted`, `fence: String?` (per ricostruire `Exchange.fence` nella promessa #7 di `untrustedContract = 1`!), `receiptsJson: String?`.
  3. **`assist_pending_deletes` (`AssistPendingFileDeleteEntity`):** coda durevole delle cancellazioni file fallite (`path` PK, `createdAtMillis`, `attempts`, `lastErrorKind`) così una cancellazione non riuscita resta segnata tra riavvii e viene riprovata fino a riuscita (P-15).
- **`Migration10To11Test`:** verifica con `MigrationTestHelper` da `10.json` con righe realistiche v10 (conversazioni, messaggi, `assist_history`, `usage_events` con `callerApp`) che tutti i dati v10 sopravvivano intatti e le nuove tabelle + indici siano operative; aggiorna anche `MigrationsTest.kt`.

### 2. Archivio copie file di PampAI (`PampaiAssistFileStorage : AiAssistFileStorage`)
- **NON** usare `DirectoryAiAssistFileStorage` così com'è (`piano.md:445-447`, P-15): scrivi l'archivio di PampAI in `core-assistant/.../assist/files/PampaiAssistFileStorage.kt` dentro `filesDir/assist_attachments/` (`tmp/` e `kept/`), con nomi casuali base64url (mai il nome del file utente, SEC-35).
- `keep(temp)`: sposta in `kept/` (copia + fsync/verifica + cancellazione temp se `renameTo` fallisce tra filesystem).
- `delete(path)`:
  - valida strettamente che `File(path).canonicalPath` stia dentro `kept/` (o `root/`), rifiutando path traversal con `IOException`;
  - prova a cancellare (`Files.deleteIfExists`); se la cancellazione fallisce o il file esiste ancora, **registra `path` in `assist_pending_deletes` E lancia `IOException`** (così `AiAssistHost.expireStoredFile` conserva il percorso e riprova, P-15);
  - se la cancellazione riesce (o il file non esiste più), rimuove eventuale riga da `assist_pending_deletes`.
- `retryPendingDeletes()`: riprova ogni riga in `assist_pending_deletes` e la rimuove solo a file effettivamente sparito.
- `sweepOrphans(referencedPaths: Set<String>)`: elimina ogni file in `kept/` non referenziato da alcuna riga di `assist_chats` (evitando di cancellare file appena creati in un'operazione concorrente: proteggi con lock/grazia), registrando eventuali errori in `assist_pending_deletes`.
- `cleanTemps()`: pulisce `tmp/` all'avvio.

### 3. Taglio pagine PDF (`PdfBoxAssistPdfPages : AiAssistPdfPages`) e lettura (`AiAssistContentFileReader`)
- Riusa `pdfbox-android` 2.0.27 già presente in `gradle/libs.versions.toml` (nessuna nuova dipendenza!).
- Inizializza `PDFBoxResourceLoader.init(context.applicationContext)` una sola volta in modo thread-safe.
- `count(file)`: carica con `PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())`, restituisce `numberOfPages`, chiude sempre in `use {}`.
- `keep(file, from, to, out)`: estrae le pagine 1-based `from..to` in un nuovo `PDDocument` con `Splitter` o copia pagine, salva in `out` in modo atomico (scrivi su `.part` poi rename), valida `from >= 1 && to >= from && to <= total`, chiude sempre entrambi i `PDDocument`. Un PDF corrotto/cifrato lancia `IOException` (che `AiAssistFileGate` converte in `file_unreadable` senza far cadere il processo).
- Per `reader`: usa direttamente `AiAssistContentFileReader(context)` di `engine-ai-bridge`.

### 4. Capacità dei modelli per i file (`PampaiAssistFileModels : AiAssistFileModels`)
- Implementa `PampaiAssistFileModels` (`core-assistant/.../assist/files/PampaiAssistFileModels.kt`) usando le API reali dell'engine:
  - `AiFileReading.of(provider, model, catalogue, visionHelper = ..., officeVerified = false)`
  - `AiOrchestratorConfig.fileTextChars(provider, contextWindow)`
  - `AiFileCost.of(provider, modelInfo)`
  - `AiAssistFileCapabilities.forModel(reading, textChars, cost)`
- Per una chat esistente (`chatId != null`), rispetta l'eventuale modello scelto per quella chat (`selectedProvider`/`selectedModel`, se ancora valido e consentito da `FreeOnlyGuard`); altrimenti seleziona il modello per documenti/profondo (`deepModel` / `chatOrder` tra i soli provider con chiave verificata e ammessi da `FreeOnlyGuard`, coerente con `ModelSelection` e `AssistExecutor.providersFor`).
- Se nessun provider verificato è pronto, restituisce `null`.

### 5. Registro `AiAssistChatStore` + Repository (`AssistChatStore` & `AssistChatRepository`)
- Implementa `AssistChatStore : AiAssistChatStore` sopra Room (`assist_chats`):
  - `put(record)` sostituisce la riga in transazione preservando i metadati PampAI (`toolsEnabled`, `selectedProvider`, `selectedModel`, `sourceKind`, `title`) se la chat esisteva già, così la copia e i dati diventano pronti insieme (§ 8.1);
  - sincronizza la cancellazione: `deleteChat(chatId)` (usata dalla UI e da revoca) ferma/attende la coda `chatQueue.withChat(chatId)`, elimina subito la copia file via `fileStorage.delete(path)` (in caso di errore resta in `assist_pending_deletes` per ritentativo, non blocca la rimozione della chat) ed elimina la riga da `assist_chats` (cascata su `assist_chat_turns`);
  - `deleteAppChats(packageName)`: elimina tutte le chat di `packageName` e **subito** tutte le loro copie file (cablata in `AssistRevocationCoordinator` sia per `forgetApp` che per `clearAppHistory`!). **Non tocca mai** le `conversations` normali di PampAI.
  - `renewFileExpiry(chatId, nowMillis, keepDays)`: rinnova `fileUntilMillis = nowMillis + keepDays * 86_400_000L` quando una domanda parte **da PampAI** e invia il file al modello!

### 6. Esecuzione protocollo 4 (`AssistExecutor` + `AssistFileChatService`)
- **Domande dall'app (`call.chat != null`, `origin = OriginApp`):**
  - Carica i turni precedenti di `call.chat.chatId` da `assist_chat_turns` e ricostruisce la cronologia rispettando `untrustedContract = 1` **Promessa #7** (turni non fidati con `Exchange.fence`, mai mescolati come istruzioni!).
  - Passa il file della chat al modello **a ogni domanda** (se `file != null` e non scaduto):
    - `AiAssistFileForm.Original` (PDF o foto): costruisce la parte multimediale/documento letta dal file locale in `kept/` (nessuna rete, Promessa #6!), imposta `AskInput(nativeDocuments = true, fileTokens = ...)` (usando la stima dell'engine / `fileTokens` salvati) e incornicia `call.chat.intro` come dato (`AiAssistPrompt.file` / `AiAssistWriting.turn(call)` — Promessa #2, mai doppia cornice!).
    - `AiAssistFileForm.Text`: legge il file UTF-8 locale tagliato a `call.chat.textChars`, incorniciato come dato (`AiAssistPrompt.file`), `nativeDocuments = false`.
  - **Dall'app sempre `tools = ToolsNone`**, `strictToolExecution = true`, **zero ricordi personali** (PA-21), **zero dopo-turno memoria**, tutto dentro `RuntimeBudgetCoordinator` + `SpendCapCoordinator` (AI-06) + `FreeOnlyGuard` + `SpendFence` + `AssistUsage(callerApp = call.caller.packageName)`.
  - Salva il turno completo in `assist_chat_turns` (`origin = OriginApp`, `untrusted`, `fence`) prima di chiudere.
- **Continuazione in PampAI («Continua in PampAI», `origin = OriginPampai`):**
  - Tutte le domande scritte in PampAI passano dalla coda **`host.chatQueue.withChat(chatId)`** (una alla volta insieme a quelle dell'app!).
  - Controlla **`AiAssistFileChecks.formFor(file, currentCaps)`** prima di inviare: se il modello attuale non legge quella forma/pagine, espone lo stato per `FluidAssistFileModelSwitch` (tornare al modello compatibile o chiedere dall'app sorgente).
  - Se il file è presente e non scaduto, invia il file al modello e **rinnova subito `fileUntilMillis`** (+30 giorni dall'ultima domanda).
  - **Strumenti spenti di serie (`toolsEnabled = false`)**:
    - per chat fidate (`untrusted == false`), l'utente può accenderli/spegnerli da `FluidAssistToolsNotice` (con conferma per ogni azione/scrittura);
    - per chat **non fidate (`untrusted == true`)**, gli strumenti restano bloccati secondo le 7 promesse di `untrustedContract = 1` (nessuna azione, nessuna rete, nessuna memoria, solo `FluidUntrusted` nel contesto!).
  - **Niente ricordi** (nessun dopo-turno / `afterTurn`) sulle chat dei file.
  - Salva il turno in `assist_chat_turns` (`origin = OriginPampai`), aggiorna `questions`, `lastAtMillis`, `last` e `fileTokens` in `assist_chats`.

### 7. Pulizia periodica e all'avvio (`AssistFileCleanupWorker` + `DataStartup`)
- `AssistFileCleanupStartupStep` (registrato in `DataStartup`, PA-22, `order = 35`, `once = false`): esegue `host.sweepFiles(startup = true)`, `fileStorage.retryPendingDeletes()`, `fileStorage.sweepOrphans(referencedPaths)` su IO (senza bloccare l'avvio se ci sono errori parziali).
- `AssistFileCleanupWorker` (`CoroutineWorker` periodico WorkManager ogni 24 ore, accodato `ExistingPeriodicWorkPolicy.KEEP` all'avvio): chiama `dataStartup.ensureReady()`, poi `host.sweepFiles(startup = false)`, `fileStorage.retryPendingDeletes()`, `fileStorage.sweepOrphans(referencedPaths)`.
- La pulizia rispetta le chat occupate (`host.chatQueue.tryWithChat`), riprova dopo riavvio le cancellazioni fallite e non elimina mai una copia la cui scadenza è stata rinnovata da PampAI.

### 8. Manifest, Host e Navigazione («Continua in PampAI» + «Dalle app»)
- **`app/src/main/AndroidManifest.xml`:** aggiorna `ASSIST_HOST` da `3` a **`4`** (e aggiorna eventuali test che controllavano `3`).
- **`PampaiAssistHosting.kt`:** collega `files = AiAssistFileHost(...)` all'`AiAssistHost` (mantenendo costruzione pigra: non apre DB finché non serve, PA-22).
- **`AssistRevocationCoordinator.kt`:** collega `onForgetChats` del costruttore `@Inject` a `assistChatRepository.deleteAppChats(packageName)`!
- **`MainActivity` + `PampaiRoot`:** quando `AssistGateActivity` apre `MainActivity` con `EXTRA_ASSIST_CHAT` (`chatId`, `app`), apre direttamente **`AssistFileChatRoute(chatId)`** se la chat esiste ed è `ready` (altrimenti Home sicura, preservando il comportamento C10/K10 per ID inesistente!).
- **`FromAppsRoute` + `FromAppsViewModel`:** mostra per ogni app **sia** le voci singole del protocollo 3 (`assist_history`) **sia** le chat dei file pronte (`assist_chats`, con nome file, numero domande, stato copia attiva/scaduta, badge «Non fidata» se `untrusted`, azione elimina chat con conferma, tocco per aprire `AssistFileChatRoute`). «Svuota app» / «Togli la cronologia» rimuove sia `assist_history` sia `assist_chats` + copie file dell'app!
- **`AssistFileChatRoute` + `AssistFileChatViewModel` (UI 4.0):**
  - Usa i componenti reali di `engine-ai-ui` (`FluidScreen`, `FluidAssistFileDisclosure` con `FluidAssistFileFacts`, `FluidAssistPagesPill` per PDF tagliato, `FluidAssistToolsNotice`, `FluidAssistFileModelSwitch` quando il modello non è compatibile, `FluidAlert` per conferma eliminazione);
  - Distingue chiaramente i turni arrivati dall'app («Da `<app>`») da quelli scritti in PampAI («In PampAI»);
  - Mostra stato esplicito se la copia del file è scaduta (`fileExpired`: la chat resta leggibile e continuabile come testo senza allegato);
  - Compositore in basso per inviare domande in PampAI (disabilitato o con stato «In coda…» se una domanda è in corso nella stessa chat).

---

## Prove d'uscita obbligatorie (tutte con nomi `< 50` caratteri)

1. **`Migration10To11Test`:** migrazione Room `v10 → v11` da `10.json` con dati v10 realistici + integrità tabelle/indici/FK cascade.
2. **`PdfBoxAssistPdfPagesTest`:** conteggio e taglio di un PDF lungo (es. 12 pagine generate in test con PdfBox → taglio pagine `3..6`, verifica 4 pagine risultanti e integrità testo), più PDF corrotto che restituisce `file_unreadable` senza crash.
3. **`PampaiAssistFileStorageTest`:** nomi casuali senza filename utente, blocco path traversal, cancellazione fallita la prima volta che lancia `IOException`, registra in `assist_pending_deletes` e riesce al ritentativo (anche simulando un riavvio con nuovo store!), più pulizia orfani `sweepOrphans` e `cleanTemps`.
4. **`AssistFileChatEndToEndTest`:** protocollo 4 completo attraverso `AiAssistHost` (`negotiate` → `4`, `assist_scope` con blocco `files`, `assist_ask` v4 con PDF tagliato e con testo, salvataggio in `assist_chats` + `assist_chat_turns`, **zero strumenti** dall'app, **zero ricordi personali** PA-21, **zero estrazione ricordi** dopo-turno, `untrusted = true` che resta marcato nei turni successivi e usa `Exchange.fence`, blocco `SpendCapCoordinator` 100%).
5. **`AssistFileContinuationAndExpiryTest`:**
   - continuazione in PampAI attraverso `host.chatQueue` (due domande concorrenti serializzate), con strumenti spenti di serie (e bloccati su chat `untrusted`);
   - cambio modello incompatibile che attiva `AiAssistFileChecks.formFor` (`file_needs_text` / `file_no_reader` / `file_pages`);
   - **scadenza a 30 giorni** (orologio finto!): prima del giorno 30 copia intatta; rinnovo del termine quando una domanda parte **da PampAI**; dopo 30 giorni dall'ultima domanda `sweepFiles()` + worker eliminano la copia lasciando la chat leggibile (`fileExpired = true`);
   - cancellazione fallita la prima volta + ripresa dopo riavvio;
   - pulizia con domanda in corso sulla stessa chat (`chatQueue.busy`: non tocca la copia finché occupata);
   - cancellazione immediata di copia e turni su **elimina singola chat**, **«Togli la cronologia»** e **«Dimentica l'app»** (senza toccare le chat normali di PampAI!).
6. **`AssistFileChatUiTest` (`:feature-assistant`):** `FromAppsRoute` con voci v3 + chat file v4; `AssistFileChatRoute` con `FluidAssistFileDisclosure`, `FluidAssistPagesPill`, `FluidAssistToolsNotice` (spenti di serie, disabilitato su `untrusted`), `FluidAssistFileModelSwitch`, distinzione «Da `<app>`» vs «In PampAI», stato `fileExpired`, navigazione da `OPEN_ASSIST_CHAT` (`MainActivity`/`PampaiRoot`).
7. **Suite completa via `gradle-slots` (una build alla volta, `--max-workers=2`):**
   - `:core-assistant:testDebugUnitTest --rerun`
   - `:feature-assistant:testDebugUnitTest --rerun`
   - `:app:testDebugUnitTest --rerun`
   - `:app:assembleDebug :app:assembleProva :app:processReleaseManifest` (verifica R8 + `lintVitalProva` verde!)
8. **Report completo** in `docs/piano-4.0/F4b-report.md` (commit, file creati/modificati, conteggi XML freschi con 0 fail/err/skip/stale, conferme integrità schemi ed `engine/`).
