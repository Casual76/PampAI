# Brief di correzioni giro 1 · F12.pampai.4b (`L1–L12`)

- **Ramo:** `f12/4b-file-chat` (base `5c7e657`)
- **Origine:** unificazione integrale delle due critiche indipendenti su `5c7e657`:
  - Critico 1 (GPT-6.2 Sol `xhigh`): `docs/piano-4.0/revisioni/F4b-critica-sol.md`
  - Critico 2 (Gemini 4 Neon `xhigh`): `docs/piano-4.0/revisioni/F4b-critica-neon.md`
- **Vincoli inderogabili:**
  - `git diff origin/main -- engine engine.properties` DEVE restare vuoto (`engine/` fermo a `31ca700`).
  - `7.json`, `8.json`, `9.json`, `10.json` byte-identici a `origin/main`; `11.json` invariato (nessun cambio di schema necessario per `L1–L12`!).
  - **TDD obbligatorio:** scrivi e verifica rosse le nuove prove di regressione `L1–L12` PRIMA delle correzioni, committandole in un commit di sole prove rosse (`test(f12.4b): prove rosse correzioni L1-L12`), poi i commit puliti delle correzioni (`core-assistant` → `feature-assistant`/`app` → aggiornamento `F4b-report.md`).
  - **VM Cloud Linux (`gradle-slots`):** UNA sola build Gradle alla volta, `--max-workers=2`, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `--rerun` dopo ogni task di test.
  - Tutti i nuovi metodi `@Test` devono avere nome `< 50` caratteri.

---

## Elenco correzioni `L1–L12`

### L1 · **Bloccante** — `OPEN_ASSIST_CHAT` («Continua in PampAI») cancellato su `Routes.Home` + bypass su `MainActivity` esportata (Neon B1 + Sol #3)
1. **Race su `Routes.Home`:** in `PampaiRoot.kt` (`:171-223`, `:535-556`), passa a `Home` solo gli ingressi di competenza della Home (`entry = pending?.takeIf { it.assistChatId == null && it.assistApp == null }`) e aggiungi la stessa guardia in testa a `EntryRequestEffect` (se `request.assistChatId != null || request.assistApp != null`, ritorna subito senza chiamare `onConsumed`). Così `EntryNavigationEffect` può completare `resolveAssistChat` su `Dispatchers.IO` e navigare a `Routes.assistChat(chatId)` sia a freddo sia dalla Home.
2. **Confine su `MainActivity` esportata:** `AssistGateActivity` (che verifica `callingPackage`, firma e `AiAssistChatLink.resolve`) rilascia un **ticket one-shot in-memory** per processo (es. `AssistGateHandoff` singleton con token `UUID` casuale + scadenza 30 s, mappato a `(chatId, app)`) e passa quel token a `MainActivity` (che lo consuma una sola volta in `entryOf`). Se un'app esterna lancia direttamente `MainActivity` (esportata) con `EXTRA_ASSIST_CHAT` senza ticket valido emesso da `AssistGateActivity`, `MainActivity` ignora la chat e apre la Home (C10/K10).

### L2 · **Bloccante** — Corsa revoca («Dimentica l'app» / «Togli la cronologia» / «Svuota tutto») vs ricezione file in volo (Sol #1 + Neon G5)
- In `AssistChatStore` (e cablata in `AssistRevocationCoordinator` + `AssistChatRepository`) aggiungi una **guardia di revoca/generazione monotonica** analoga a K4 di `AssistHistoryStore` (zero dipendenza dal clock civile):
  - `beginOwnerRevoke(owner)` / `endOwnerRevoke(owner, isAllowed)` (per `forgetApp`) e avanzamento generazione per `deleteAppChats(owner)` / `deleteAllChats()`.
  - Registra la generazione d'ingresso di ogni `chatId` al primo `put(record)` (es. la riga iniziale `ready = false` o, se mancante, all'ammissione/prima scrittura).
  - Quando `AssistChatStore.put(record)` viene chiamato (es. da `AiAssistHost.commit` dopo `storage.keep`):
    - se per `record.owner` è in corso una revoca (`revoking > 0`), OPPURE la generazione associata a `record.chatId` è `< minAcceptedGen(owner)`, OPPURE il gate di ri-autorizzazione è attivo e `!isAllowed()` (o il `chatId` non ha una generazione post-revoca): **rifiuta il salvataggio**, **NON ricreare la riga**, ed **elimina subito** `record.file?.path` tramite `storage.delete(path)` (registrando in `assist_pending_deletes` se fallisce)!
  - Per «Togli la cronologia» e «Svuota tutto»: incrementa la generazione minima accettata (per `owner` o globale) sotto lo stesso lock di `put` così un `commit` di una `newChat` ammessa prima della cancellazione non può mai riapparire dopo.

### L3 · **Bloccante** — Difesa fail-closed sul taglio PDF (`PdfBoxAssistPdfPages` + `AssistExecutor`), PDF cifrati e SEC-35 (Sol #2 + Sol #11 + Neon N3)
1. **Difesa contro fallimento sostituzione `.cut` nell'engine (Sol #2):** in `AssistExecutor.fileChatPlan`, prima di leggere i byte di un file `Original` con `AiAssistFileTypes.isPdf(file.mime)` e `file.pages != null && !file.pages.whole`, verifica con `pdfPages.count(localFile) == file.pages.count`. Se il file locale ha un numero di pagine diverso (es. tutte le 12 pagine invece delle 4 richieste perché `renameTo` in `AiAssistFileGate` R34 è fallito silenziosamente), **rifiuta subito** con `AiAssistException(AiAssistError(AiAssistError.FileUnreadable))` prima di qualsiasi chiamata al modello!
2. **PDF cifrati anche con password utente vuota (Sol #11):** in `PdfBoxAssistPdfPages.count` e `keep`, subito dopo `PDDocument.load(...)`, verifica `if (doc.isEncrypted) throw IOException("PDF protetto")` (che `AiAssistFileGate` trasforma in `file_unreadable`).
3. **Zero log di metadati PDF (Sol #11 SEC-35) e cleanup `.part` su `Error` (Neon N3):** sostituisci `Splitter` (che in PdfBox 2.0.27 logga nomi di chiavi del dizionario info del PDF) con la copia diretta delle pagine `from..to` in un nuovo `PDDocument` (`target.importPage(src.getPage(idx))` su 0-based `(from - 1)..(to - 1)` — nessuna copia del dizionario info né log di PdfBox!), e usa `var committed = false` con `finally { if (!committed) runCatching { part.delete() } }` così anche `OutOfMemoryError`/`StackOverflowError` puliscono sempre il `.part`.

### L4 · **Grave** — Nessuna regressione di `last` + redazione `AiAssistRedaction.scrub` su `last.answer` (Sol #4 + Sol #5)
1. **Monotonicità di `last` (Sol #4):** in `AssistChatStore.toEntity(old)` (usato da `put`) e `recordQuestion`: se `old != null && old.lastAtMillis != null && newLastAtMillis != null && newLastAtMillis < old.lastAtMillis` (o se esiste già un turno più recente in `assist_chat_turns` con `requestId == old.lastRequestId` e diverso da quello in scrittura), **conserva** i campi `last*` di `old` (pur mantenendo l'aggiornamento di `questions`, `file`, ecc.). Così un `finish()` dell'host ritardato fuori da `chatQueue` non sovrascrive mai `last` con un turno più vecchio!
2. **Redazione uniforme (Sol #5):** in `AssistExecutor.saveTurn` / `AssistFileChatService`, applica `AiAssistRedaction.scrub(...)` sia a `question` sia ad `answer` prima di scrivere `lastAnswer` (e prima di restituirlo/salvarlo in `recordQuestion`), allineando i turni PampAI alla stessa redazione applicata dall'host ai turni da app.

### L5 · **Grave** — Scelta modello atomica (singola decisione `choose` → `formFor` → `provider`) + fallback OpenRouter `freeOnly` (Sol #6 + Neon G4)
1. **Fallback OpenRouter e `freeOnly` in `PampaiAssistFileModels.choose` (Neon G4):** allinea i candidati per ogni provider verificato a `ProviderFactory`:
   - per ogni provider nell'ordine `chatOrder` (con chiave verificata), prova in ordine i candidati non vuoti: `deepModel(p)`, `chatModel(p)`, e per `ProviderId.OPENROUTER` anche `AiModelStyle.OPENROUTER_FREE_ROUTER` / `AiModelStyle.OPENROUTER_CHAT_FALLBACK` (quando `freeOnly` è attivo o nessun modello esplicito è salvato), filtrando ogni candidato con `AiFreeOnly` / `FreeOnlyGuard`.
   - Così con OpenRouter verificato e `freeOnly = true` (anche con `deepModel` salvato a pagamento o default nulli) `choose` non ritorna più `null` (`not_ready`).
2. **Decisione singola atomica (Sol #6):** `AssistExecutor` e `AssistFileChatService` eseguono **una sola volta** `models.choose(chatId)` per domanda: controllano `AiAssistFileChecks.formFor(file, choice.capabilities)` su **quella** `Choice` (bloccando prima del trasporto se incompatibile!), usano `choice.capabilities.text.chars` come `textChars` effettivo, e costruiscono il `ReadyProvider` **direttamente da `(choice.provider, choice.model)`** senza richiamare una seconda `choose()`!

### L6 · **Grave** — Persistenza onesta dei turni (`fileChatPlan` dentro `try` + errore esplicito se `appendTurn` fallisce) (Sol #7 + Neon M5)
1. Sposta `fileChatPlan(...)` **dentro** il blocco `try { ... } finally { ... }` di `AssistExecutor.execute` (usando `chat.chatId`, indipendente da `plan`), così anche un fallimento in preparazione (`NotReady`, `FileExpired`, `FileUnreadable`, incompatibilità modello) salva il turno fallito in `assist_chat_turns`.
2. In `AssistExecutor.saveTurn` / `AssistFileChatService`: se `appendTurn` fallisce, **NON** ingoiare l'errore e **NON** avanzare `recordQuestion` con esito `Done` — propaga un errore esplicito (`AssistFilePersistenceException` → `Outcome.PersistenceFailed` in `AssistFileChatService`, distinto dal fallimento del provider, senza ritentare il provider!).

### L7 · **Grave** — Singolo `popBackStack()`, eliminazioni durevoli K6 e zero blocking/I/O sul Main thread (Neon G1 + G2 + N1 + Sol #8)
1. **Un solo `popBackStack()` (Neon G1):** in `AssistFileChatRoute` usa una guardia locale idempotente (`var left by remember { mutableStateOf(false) }`, `val leave = { if (!left) { left = true; onBack() } }`) e un unico percorso di uscita quando `state.missing` diventa `true` (senza un secondo `onDone()` ridondante).
2. **Zero Main-thread I/O / `runBlocking` + scope durevole K6 (Neon G2 + G1 + Sol #8):**
   - Sposta `AssistChatStore.mutate` su `withContext(io) { synchronized(this@AssistChatStore) { runBlocking(io) { dao().block() } } }` (mai blocco sincrono sul Main thread del chiamante!).
   - Sposta `AssistChatRepository.deleteChat`, `deleteAppChats`, `deleteAllChats` su `withContext(io)` dentro uno scope applicativo durevole (`SupervisorJob() + io` + `NonCancellable`, identico a `AssistRevocationCoordinator.runDurable`), così né `AssistFileChatViewModel.delete`, né `FromAppsViewModel.deleteFileChat` / `clearAll` bloccano Main o si interrompono a metà se l'utente chiude la pagina (K6)!
   - In `AssistChatStore.observeChats` / `observeChat` / `observeTurns` rispetta PA-22 (attende che `dataStartup` sia usabile prima di aprire il DAO, Neon N1).
   - Aggiorna il commento in `AssistGateActivity.kt:20` per precisione e aggiungi la verifica di `AssistFileCleanupEntryPoint` in `DataStartupWiringTest` (Neon N1).

### L8 · **Grave** — `correctFileTokens` esatto su `Original` e `Text` + rinnovo 30 giorni solo dopo invio reale (Neon G3 + Sol #10)
1. **`correctFileTokens` (Neon G3 + Sol #10):**
   - Calcola `historyChars` **prima** di `orchestrator.ask(...)` (sui soli turni ricostruiti passati all'orchestratore, MAI dopo che `ask` ha aggiunto il turno corrente!).
   - In `FileChatPlan` conserva `nonFileQuestionChars` (solo `intro + turn.user`, **escludendo** il blocco `<file-…>` della forma `Text`!) così sulle chat `Text` il file non viene mai sottratto da sé stesso!
   - Salta `correctFileTokens` se il turno ha eseguito chiamate a strumenti (i cui schemi/risultati falserebbero il conto) o se `file == null`.
   - Salva e riusa `fileTokens` in modo coerente con la forma/modello (se la forma è `Text` e cambia `textChars`, usa la nuova stima se diversa invece di un vecchio valore stantio).
2. **Rinnovo 30 giorni solo su invio reale (Sol #10 + Neon M2):** rimuovi `store.renewFileExpiry(...)` anticipato da `AssistFileChatService.ask` prima della verifica budget/esecuzione; rinnova `fileUntilMillis` **solo dopo** che il tentativo è stato ammesso ed eseguito verso il modello (dentro `AssistExecutor` dopo `orchestrator.ask` riuscito o appena il provider ha ricevuto il file — MAI se bloccato da `SpendCap`, `FreeOnly` o `NotReady`!).

### L9 · **Medio** — Archivio copie robusto, ordine `AssistFileCleanup`, `Result.retry()` e guarigione automatica `FileExpired` (Sol #9 + Neon N2 + M2 + N4)
1. **`PampaiAssistFileStorage` (Sol #9 + Neon N2):**
   - `inside(path)` verifica e restituisce il `canonicalFile` (`f`), rifiutando `f.isDirectory` (impedisce di passare `kept/` o `tmp/` a `delete`).
   - In `keep(temp)`, il fallback `copyTo` scrive in `try { ... } catch (t: Throwable) { runCatching { target.delete() }; throw t }` così nessun file parziale resta in `kept/`.
   - In `AssistChatRepository.deleteChat`: se `storage.delete(path)` fallisce e fallisce anche `addPending`, logga solo il tipo d'errore (SEC-35) e non maschera silenziosamente senza diagnostica.
2. **Ordine pulizia e `Result.retry()` (Neon M2 + N4):**
   - In `AssistFileCleanup.run(startup)`: chiama **`storage.retryPendingDeletes()` PRIMA di `host().sweepFiles(startup)`** (così se un file scaduto si cancella al retry, `sweepFiles` aggiorna immediatamente `assist_chats` senza aspettare 24 ore!), e non rieseguire `sweepFiles(true)` una seconda volta se `hosting` ha appena costruito `host` in quella chiamata.
   - In `AssistFileCleanupWorker.doWork()`: restituisci `Result.retry()` se `report.pendingLeft != 0` (e `Result.success()` solo quando `pendingLeft == 0`).
3. **Guarigione `FileExpired` (Neon M2):** se durante `AssistFileChatService.ask` / `AssistExecutor.fileChatPlan` la copia risulta scaduta (`fileUntilMillis <= now`) o assente su disco (`!localFile.isFile`), marca subito la riga in Room (`store.markFileExpired(chatId, now)` → `filePath = null, fileRemovedAtMillis = now`) così la chat non resta mai bloccata in `FileExpired` permanente e la domanda successiva continua pulita senza allegato!

### L10 · **Medio** — Strumenti accesi in chat file fidata: niente `WebTools` senza conferma (Neon M6)
- In `AssistFileChatService.ask`, quando `toolsEnabled == true` su una chat fidata (`untrusted == false`), usa `AiAssistRequest.ToolsCallerOnly` (o escludi esplicitamente `WebTools` finché non arriva la conferma per uscita dati in `.4d`), così `cerca_web`/`leggi_pagina` non possono esfiltrare dati di un file privato verso Internet senza conferma dell'utente, mantenendo vera la promessa di `FluidAssistToolsNotice`.

### L11 · **Medio** — Pulizia UI 4.0 (`AssistFileChatRoute`, `AssistFileChatViewModel`, `FromAppsRoute`, `AssistAppsRoute`) (Neon M1–M4, N5 + Sol #12–#13)
1. **`fileActive`/`fileExpired` basati anche sull'ora (Sol #12 + Neon M2):** `AssistFileChatModels` controlla `now < chat.fileUntilMillis` (passando `clock`), così scaduti i 30 giorni la UI mostra subito lo stato scaduto anche prima del giro del worker.
2. **Bozza preservata su blocco + `ON_RESUME` + `modelName` + `keepDays` + pillola pagine + banner Info (Sol #12–#13 + Neon M1, M4, N5):**
   - In `AssistFileChatViewModel`: NON svuotare il testo del compositore quando `ask()` termina con `Outcome.Blocked` o errore (svuota solo a domanda realmente accettata/inviata!);
   - Esponi `modelName` reale da `models.choose(chatId)` a `FluidAssistFileModelSwitch` così compare la riga «chiedi da `<app>`» (M1);
   - Chiama `viewModel.refresh()` anche su `ON_RESUME` in `AssistFileChatRoute` (N5);
   - Usa `keepDays` proveniente dall'host invece di `30` hardcoded (N5);
   - Mostra `FluidAssistPagesPill` solo quando il PDF è parziale (`!whole`, Sol #13) e al tocco su «cambia» mostra un banner informativo `FluidTone.Info` separato (titolo `"Pagine scelte dall'app"`, MAI il banner rosso `FluidTone.Danger` «Domanda non riuscita», M4!).
3. **`FromAppsRoute` e `AssistAppsRoute` (Neon M3 + N5):**
   - In `FromAppsRoute`: calcola `entriesCount` e `chatsCount`, usa `entriesCount + chatsCount` nei chip filtro (`Tutte (N)`, `<App> (N)`) e nel sottotitolo, e ometti `"0 voci salvate"` / `"tutte le 0 voci"` nelle righe di gruppo e nei dialoghi quando `entries.isEmpty()`!
   - In `AssistAppsRoute`: cita anche le chat dei file e le loro copie nei dialoghi «Togli la cronologia» e «Dimentica l'app».

### L12 · **Qualità prove** — Prove rosse reali e non tautologiche (tutte `< 50` caratteri)
Sostituisci il test tautologico `pagesKeptForPdfChatAreShown` e aggiungi prove mirate e concrete per ogni correzione `L1–L11`:
1. **L1:** test Compose con `EntryNavigationEffect` + `EntryRequestEffect` montati insieme e `resolveAssistChat` sospeso (`yield()` / IO) che apre davvero `assist-chat/{chatId}`; test su `MainActivity` con `EXTRA_ASSIST_CHAT` diretto senza ticket del gate → cade su Home.
2. **L2:** barriera durante `storage.keep` + `forgetApp` completato + ripresa di `keep` → `put(ready = true)` rifiutato, chat non in DB, copia eliminata; stesso test per `clearAppHistory` / `deleteAllChats`.
3. **L3:** PDF 12 pagine con taglio simulato non sostituito → `AssistExecutor` rifiuta `file_unreadable` con 0 chiamate HTTP; PDF cifrato con password utente vuota → `file_unreadable`; test `.part` ripulito su errore.
4. **L4:** turno app la cui finalizzazione `recordChat` arriva dopo un turno PampAI successivo → `last` resta il turno PampAI più recente; turno PampAI con marcatore redazione → `last.answer` redatto.
5. **L5:** OpenRouter verificato + `freeOnly = true` con `deepModel` a pagamento e con default nullo → `choose` trova modello gratuito valido; cambio modello tra controllo e invio impossibile (decisione singola verificata).
6. **L6:** `fileChatPlan` in errore salva il turno fallito; `appendTurn` che lancia non marca successo né avanza `recordQuestion`.
7. **L7:** `AssistFileChatRoute` su `NavHost` reale elimina chat e fa un solo `popBackStack()` (torna a `FromApps`, non a `Home`); `deleteFileChat`/`clearAll` non eseguono I/O sul Main thread e completano anche se lo scope chiamante si annulla; `DataStartupWiringTest` copre `AssistFileCleanupEntryPoint`.
8. **L8:** `correctFileTokens` con `Usage(promptTokens = ...)` su `Original` e su `Text` (su `Text` non sottrae il file da sé stesso!); tentativo negato da `SpendCap` al 100% NON rinnova `fileUntilMillis`.
9. **L9:** `FileExpired` azzera `filePath` così il turno successivo riesce senza file; `retryPendingDeletes` prima di `sweepFiles` aggiorna subito la riga scaduta; `AssistFileCleanupWorker` istanziato via `ResearchWorkerFactory.createWorkerWithDefaultFallback` e restituisce `Result.retry()` con pending residui.
10. **L10:** chat file fidata con `toolsEnabled = true` non espone `cerca_web`/`leggi_pagina` al modello.
11. **L11:** `AssistFileChatUiTest` verifica `fileExpired` per clock oltre 30 gg, bozza conservata su blocco, `FluidAssistPagesPill` nascosta su PDF intero e banner `Info` (non `Danger`) su «cambia», `FromAppsRoute` con 0 voci v3 e 2 chat v4 senza `"0 voci"`.
