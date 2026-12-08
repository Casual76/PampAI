# F12.pampai.19 · Verifica 1 · critico indipendente #2 (Opus 5.5 high)

- **Worktree:** `D:\t3-worktrees\pampai\f12-19`, ramo `f12/19-import-classeviva`, HEAD `271e775` (da `main` `fef9ada`)
- **Perimetro letto:** `F19-brief.md`, `F19-report.md`, tutto `git diff fef9ada..271e775` (file nuovi per intero), contratto
  P-04 dell'engine (`AiAssistImport.kt`, `AiAssistImportInbox.kt`, `AiAssistImportProtocol.kt`, `AiAssistHost.importChats`,
  `AiAssistHostProvider.call/dispatchImportOrNegotiate`), `HistoryCompactor` / `AiOrchestrator` per la storia, `AssistChatStore`,
  `AssistChatRepository`, `AssistRevocationCoordinator`, `AssistFileChatService`, `DatabaseModule`.
- **Modalita':** sola lettura. **Gradle NV · dispositivo NV** (nessuna build, nessun test eseguito da me, nessun dispositivo).

## Verdetto: **NON SI UNISCE**

Un rilievo bloccante (B1): la «fotografia» `turnsJson` sta in **una sola riga** che con un filo grande (consentito dal
protocollo fino a 8 MB) supera la `CursorWindow` di Android (2 MB) e non si rilegge piu': idempotenza, «risposta persa dopo
il commit» e aggiornamenti di quel filo falliscono per sempre (`save_failed`). Il resto e' solido; la correzione proposta non
cambia lo schema v13 (solo le query del DAO), quindi e' piccola.

---

## 1. Integrita' Git e immutabili — OK

- Submodule `engine/` `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` sia in `fef9ada` sia in `271e775`; nessun file sotto
  `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, `AndroidManifest.xml` nel diff.
- `7.json`..`12.json` identici (`git diff --quiet` su tutti e sei).
- `13.json` confrontato con `12.json` via script: unica differenza la tabella `assist_imported_threads` (nessuna tabella
  cambiata o tolta), `version 13`, PK `(owner, externalId)`, FK `chatId → assist_chats(chatId) ON DELETE CASCADE`, indice
  unico `index_assist_imported_threads_chatId`. Allineato a `AssistImportedThreadEntity` e a `PampaiDatabase` v13.
- Worktree pulito.

## 2. Room v12 → v13 — OK

- `AssistImportedThreadEntity` / `AssistImportedThreadDao` come da brief; `toString()` con le sole ore (SEC-35);
  `AutoMigration(from = 12, to = 13)` puramente additiva; `PAMPAI_DB_VERSION = 13`.
- `AssistChatDao.upsert` e `AssistImportedThreadDao.upsert` sono `@Upsert` (niente `REPLACE` → nessuna cascata involontaria
  sui turni appena scritti nella sostituzione). `AssistChatTurnEntity` non ha indici unici su `requestId`/`seq`: i doppioni
  importati non fanno fallire l'insert.
- `Migration12To13Test` (righe v12 inventate, PRAGMA PK/indice/FK, cascata SQL e Room, `@Upsert`, identityHash + SHA-256
  di `7..12.json`), `MigrationsTest` fino a `12 → 13`; `Migration11To12Test` portato a `>= 12` (giustificato nel rapporto).
- `DatabaseModule` usa `FrameworkSQLiteOpenHelperFactory` (via `KeepCorruptOpenHelperFactory`): le letture passano dalla
  `CursorWindow` di Android — vedi B1.

## 3. Semantica di `PampaiAssistChatImporter` — fedele, con B1

- Ordine delle decisioni equivalente a `InMemoryAiAssistChatImporter`: nuovo → `Imported`; `canReplace && !turni PampAI` →
  sostituzione (stesso `chatId`, `toolsEnabled`/`selectedProvider`/`selectedModel`/`untrusted`/`sourceKind` conservati
  perche' la riga e' letta dentro la stessa transazione e sotto lo stesso lucchetto di `setToolsEnabled`/`setSelectedModel`);
  poi `alreadyCovered` → `AlreadyImported`; altrimenti `Conflict`. `canReplace`/`alreadyCovered`/`startsWith` identici
  all'engine; con turni `OriginPampai` un aggiornamento diventa `Conflict` e un re-invio coperto `AlreadyImported`: i turni
  di PampAI non si perdono mai.
- `pairImportTurns`: U+A → un turno; U orfano/di fila → sola domanda; A in testa/di fila/in coda → sola risposta; doppioni
  conservati; `outcome` normalizzato (`null`/vuoto/`done`/`ok`/`completed`/`success` → `done`), `turnsJson` verbatim.
  L'engine garantisce testi non vuoti (`validTurn`), quindi nessun turno vuoto del tutto.
- Fail-closed: `require` su chiamante/`externalId`/turni, JSON illeggibile → `IllegalStateException` → `save_failed`,
  messaggi neutri. Round-trip `encodeTurns`/`decodeTurns` fedele al bit sui campi di `AiAssistImportTurn` (uguaglianza data class).
- **Corse e lucchetti** (analisi statica): `runImportWrite` = `ensureUsable()` **fuori** dal lucchetto (PA-22, attesa
  `WAIT_MILLIS` 10 s su filo Binder) → `synchronized(store)` → controllo `revoking`/`clearingOwner`/`clearingAll` sotto
  `guardLock` → `runBlocking(io) { withTransaction }`. L'ordine e' sempre *monitor del registro → transazione Room*, come in
  `put`, `appendTurn`, `removeChat`; nessun `withTransaction` del progetto prende il monitor del registro al suo interno
  (gli unici altri sono in `ConversationsRepository`). `chatQueue.withChat` → monitor (in `removeChat` e nelle domande di
  PampAI) non ha il percorso inverso: l'import non entra mai nella fila delle chat. `beginOwnerClear`/`beginAllClear`
  prendono il monitor solo per alzare il contatore e lo rilasciano. **Nessuna inversione di lucchetto / deadlock trovata.**
- `forgetApp`: ora `onEndForgetChats` sta nel `finally` esterno dopo `onForgetChats`, quindi la finestra fra `forget` e la
  cancellazione e' coperta (provata da `forgetAppWindowRefusesImport`); un errore di `historyStore.endForget` salta ancora
  `deleteApp`/`onForgetChats` e i passi della memoria, come prima del cambio (nessuna regressione; anzi `onEndForgetChats`
  ora gira comunque).

## 4. PA-22, sicurezza, SEC-35 — OK

- Nessuna apertura eager: `PampaiAssistHosting` prende `dagger.Lazy<PampaiAssistChatImporter>` e la avvolge in un `lazy`;
  `PampaiAssistChatImporter` prende solo `AssistChatStore` (che tiene `dagger.Lazy<PampaiDatabase>`);
  `PampaiApplication.assistChatImporter()` e `PampaiAssistHost.chatImporter()` non toccano Room; `DataStartupWiringTest`
  aggiornato (DAO tra i vietati, importer tra i controllati). `notReadyFailsClosedWithoutLeaks` conta zero aperture.
- Identita': il pacchetto arriva solo da `AiAssistHostProvider.call` (`Binder.getCallingUid()` → `trustedCaller` →
  `importChats` con `ScopeImport && !blocked`); la chiave e' `(callerPackage, externalId)`; `Denied` → `not_authorized`;
  `NotAsked` dopo «Dimentica l'app» ammesso (`runImportWrite` non guarda `gates`), provato in `guardsRefuseImportDuringClears`.
- SEC-35: nessun log nell'importer; eccezioni con testi fissi; l'engine non inoltra mai il messaggio (`save_failed`).

## 5. Continuazione e UI — OK con N1/N2

- `TextChatPlan.toConversation`: domanda sola → `messages = [User(q)]`, risposta sola → `messages = [Assistant(a)]`, vuoto
  saltato. Sul percorso normale (`longHistory = true` di serie, `HistoryCompactor.replay` → `replayOf` usa `messages`) non
  esce mai un messaggio vuoto (asserito in `orphansAndDuplicatesContinueInPampai`). Vedi N1 per gli altri percorsi.
- UI: sottotitolo «Chat importata · <app>», card «Chat importata · N domande», «N chat importate» in sottotitolo/gruppo,
  conferme senza «file» (singola, app, svuota tutto: il suffisso «con le copie dei file» solo se `gFileChats > 0`),
  segnaposto «Continua la chat…» e avviso strumenti delle chat di testo (`isText = true`), riga della domanda solo se non
  vuota, strumenti spenti di serie. Le stringhe sono italiane fisse come il resto di «Dalle app»/pagina chat (nessuna
  versione inglese, ma nessuna regressione: e' lo stile esistente delle due schermate).

## 6. Test — buona copertura, un buco legato a B1

- 24 nuovi `@Test`, il nome piu' lungo 37 caratteri (< 50).
- `AssistChatImportEndToEndTest` (16) passa dal client vero al provider vero dell'engine e su Room WAL: copre tutto il §4.3
  del brief (lotti, idempotenza con ack perso, estensioni/correzioni, 3 conflitti, turni PampAI, multi-blocco + manomissione
  + buco, orfani e «Continua», namespace, non autorizzati, 8 client + 8 fili in parallelo, PA-22, riga corrotta, guardie,
  finestra di «Dimentica l'app», pulizie e reimport). `PampaiAssistHostTest` +4 sul provider di `:app` (con
  `InMemoryAiAssistChatImporter`: il cablaggio reale `PampaiApplication → assistHosting.chatImporter` non e' esercitato da
  una prova, solo dalla compilazione Hilt — accettabile). `AssistImportUiTest` 2.
- Il filo «grande» del test (136 turni, ~1,8 MB di `turnsJson`) resta sotto i 2 MB e Robolectric non applica la
  `CursorWindow`: B1 non puo' emergere dalle prove attuali.
- Non verificato da me: gli esiti dichiarati nel rapporto (1.179 prove, una caduta fragile di `.4b` verde al rigiro).

---

## Rilievi

### Bloccanti

**B1 · `turnsJson` oltre ~2 MB non si rilegge: il filo grande resta bloccato in `save_failed`**
- Dove: `core-assistant/.../db/AssistImportedThreads.kt:42` (colonna unica `turnsJson`), `:52` (`get` seleziona `*`), `:58`
  (`byOwner` idem); letto in `core-assistant/.../assist/imports/PampaiAssistChatImporter.kt:79`.
- Perche': il protocollo ammette fili fino a `MaxThreadBytes = 8 MB` (`AiAssistImportProtocol.kt:18`, max 4096 turni da
  16K caratteri). La prima importazione scrive la riga senza problemi (nessuna lettura, `existing == null`), ma ogni lettura
  successiva di quella riga passa da `SQLiteCursor`/`CursorWindow` (Room 2.8.4 su `FrameworkSQLiteOpenHelperFactory`), che
  su Android 9+ e' di 2 MB per riga: oltre, `SQLiteBlobTooBigException` («Row too big to fit into CursorWindow»).
- Scenario: ClasseViva migra un filo lungo (~2–8 MB) → `Imported` e commit; l'ack si perde (o l'app riprova un lotto, o il
  filo cresce e viene riesportato) → `imported.get()` lancia → l'engine risponde `save_failed` → l'app non riceve mai la
  conferma e riprova all'infinito; un aggiornamento lecito non entra mai; la chat in PampAI resta ferma alla prima versione.
  Niente perdita di dati (fail-closed), ma l'idempotenza «risposta persa dopo il commit → `AlreadyImported`» richiesta da
  P-04 e dal brief (§1.3, §4.3) non vale per i fili grandi. `byOwner` (oggi non usato) fallirebbe per tutta l'app.
- Fix consigliato (**senza cambiare lo schema v13**, quindi `13.json` invariato):
  1. `get`/`byOwner` restituiscono una proiezione senza `turnsJson` (es. `owner, externalId, chatId, title, createdAtMillis,
     updatedAtMillis, length(turnsJson) AS turnsChars`);
  2. una query `SELECT substr(turnsJson, :from, :count) FROM assist_imported_threads WHERE owner = :owner AND externalId = :externalId`
     letta a fette (es. 256K caratteri: ≤ 1 MB in UTF-8 anche coi caratteri da 4 byte) dentro la stessa transazione, poi
     `decodeTurns` sulla stringa ricomposta;
  3. una prova: filo da ~6–8 MB importato, poi re-inviato (`AlreadyImported`) ed esteso (`Imported`), con un controllo che
     nessuna query del DAO selezioni la colonna intera; e nel giro sul Tab S9 (§5 del brief) un seed > 2 MB con re-invio.
  Alternativa piu' pulita ma piu' grande: una tabella figlia dei turni importati (richiede di rigenerare `13.json` ora, finche'
  v13 non e' su `main`).

### Non bloccanti

**N1 · Su `shortened`/`compact` i turni orfani diventano ancora `User("")` / `Assistant("")`**
- Dove: `core-assistant/.../assist/AssistExecutor.kt:976-1000`; nell'engine `HistoryCompactor.shortened`
  (`engine/engine-ai/.../orchestrator/Conversation.kt:405`) e `compact` (`build`, stessa classe) ignorano `Exchange.messages` e
  scrivono sempre `User(question)` + `Assistant(answer)`.
- Quando: `AiOrchestrator.trimForContext()` (`AiOrchestrator.kt:668-669`, il ritentativo `TrimAndRetry` per contesto troppo
  lungo — proprio il caso tipico di una chat importata lunga), e `ContextMeter` (`compact`, solo stima). Un fornitore che
  rifiuta testi vuoti fa fallire il ritentativo.
- Fix: lato PampAI, in `toConversation` piegare gli orfani negli scambi vicini (un `Assistant` orfano in coda alla risposta
  dello scambio prima, un `User` orfano in testa alla domanda dello scambio dopo; un orfano in testa senza vicini con un
  segnaposto non vuoto), oppure chiedere all'engine (backlog R36) che `shortened`/`compact` rispettino `messages` o saltino i
  vuoti. Aggiungere una prova su `HistoryCompactor.shortened(plan.toConversation(...))`.

**N2 · Alternanza dei ruoli con orfani (rischio da verificare su fornitore reale)**
- Con `replay` un `Assistant` orfano in testa produce una storia che comincia con `Assistant`, e un `User` orfano in coda
  seguito dalla domanda nuova produce due `User` di fila. OpenRouter/Groq di solito lo accettano; Gemini
  (`GeminiProvider.kt:314-322`, ruoli `user`/`model` mappati 1:1) va provato. Fix possibile: lo stesso piegamento di N1.
  Da coprire nel giro sul dispositivo («Continua in PampAI» su una chat con `Assistant` orfano in testa).

**N3 · `hasLocalPampaiTurns` carica tutti i turni col testo** — `PampaiAssistChatImporter.kt:93`
- Fino a 4096 turni × 16K caratteri in memoria dentro la transazione, sotto il monitor del registro, a ogni re-invio. Basta
  `SELECT EXISTS(SELECT 1 FROM assist_chat_turns WHERE chatId = :chatId AND origin = 'pampai')`.

**N4 · «N domande» conta anche le risposte orfane** — `PampaiAssistChatImporter.kt:122` e `:135`
- `questions = paired.size` include i turni con la sola risposta (es. il saluto iniziale dell'assistente di ClasseViva): la
  card dice «2 domande» per una sola domanda. Contare `paired.count { it.question.isNotBlank() }` (o accettarlo e scriverlo).

**N5 · `lastAtMillis` dal clock dell'app sorgente** — `PampaiAssistChatImporter.kt:123`, `:136`
- Un `updatedAtMillis` nel futuro (orologio sbagliato dell'app) tiene la chat in cima a «Dalle app» e, continuandola in
  PampAI, `recordLast` la giudica «piu' vecchia» (`AssistChatStore.older`, confronto per ora quando la `lastRequestId`
  importata manca) e non aggiorna l'ultima domanda. Fix: `minOf(thread.updatedAtMillis, clock())` per `lastAtMillis`
  (il filo in `assist_imported_threads` resta verbatim).

**N6 · Nota di documentazione: le chat importate non entrano in `chatGenerations`**
- `runImportWrite` scrive direttamente col DAO, senza `refuses()`: dopo un qualsiasi «Svuota tutto» o «Togli la cronologia»
  nello stesso processo un `put` dell'ospite su quella chat sarebbe rifiutato. Oggi e' irraggiungibile (il `chatId` e' a caso
  e non arriva mai all'app; «Continua in PampAI» usa `appendTurn`, che non passa dalla guardia), ma conviene scriverlo nel
  KDoc di `runImportWrite` perche' un futuro uso di `put` su queste chat non si rompa in silenzio.

---

## Stato

- **Verdetto:** **NON SI UNISCE** — 1 bloccante (B1), 6 non bloccanti (N1–N6).
- **Gradle NV · dispositivo NV.**
