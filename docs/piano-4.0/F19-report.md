# Rapporto F12.pampai.19 — Le conversazioni di ClasseViva in «Dalle app» (`assist_import`, P-04)

- **Ramo:** `f12/19-import-classeviva` (da `main` `fef9ada`)
- **Submodule `engine/`:** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (Fluid Engine R35, **non modificato**)
- **Protocollo Assist:** `ASSIST_HOST = 5` invariato (nessuna modifica ad `AndroidManifest.xml`); `assist_import` e' una
  capacita' negoziata in `negotiate` (`import: { version: 1 }`)
- **Database Room:** `v12 → v13` (`AutoMigration(from = 12, to = 13)`, tabella `assist_imported_threads`)

---

## 1. Commit

| Commit | Contenuto |
|---|---|
| `37c1020` | Room `v12 → v13`: `AssistImportedThreadEntity`/`AssistImportedThreadDao`, `PampaiDatabase`, `13.json`, `Migration12To13Test`, `MigrationsTest`, `Migration11To12Test` |
| `0bbc720` | `PampaiAssistChatImporter`, `AssistChatStore.runImportWrite` e guardie di cancellazione, `AssistChatRepository`, `AssistRevocationCoordinator.forgetApp`, `AssistExecutor.TextChatPlan`, `PampaiAssistHosting.chatImporter`, `AssistChatImportEndToEndTest`, parametro `importer` in `AssistTextChatEndToEndTest` |
| `c3b6115` | `:app`: `AssistHostSource.assistChatImporter`, `PampaiApplication`, `PampaiAssistHost.chatImporter`, `DataStartupWiringTest`, `PampaiAssistHostTest`, `AssistTestApp` |
| `e18c21f` | UI: `AssistFileChatModels`, `FromAppsRoute`, `AssistFileChatRoute`, `AssistImportUiTest` |
| *(questo commit)* | Rapporto `docs/piano-4.0/F19-report.md` |

---

## 2. File creati e modificati

### Modulo `:core-assistant`
- **Creati:**
  - `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/13.json` (esportato da KSP)
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/AssistImportedThreads.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/imports/PampaiAssistChatImporter.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/db/Migration12To13Test.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/imports/AssistChatImportEndToEndTest.kt`
- **Modificati:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/db/PampaiDatabase.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistChatStore.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistChatRepository.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistRevocationCoordinator.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/PampaiAssistHosting.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/db/MigrationsTest.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/db/Migration11To12Test.kt` (solo `assertEquals(12, …)` → `>= 12`)
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/texts/AssistTextChatEndToEndTest.kt` (solo il nuovo
    parametro `importer` nelle due costruzioni del costruttore `@Inject` di `PampaiAssistHosting`)

### Modulo `:feature-assistant`
- **Creati:** `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistImportUiTest.kt`
- **Modificati:** `AssistFileChatModels.kt`, `FromAppsRoute.kt`, `AssistFileChatRoute.kt`
  (in `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/`)

### Modulo `:app`
- **Modificati:** `app/src/main/kotlin/dev/pampa/pampai/PampaiApplication.kt`,
  `app/src/main/kotlin/dev/pampa/pampai/assist/AssistHostSource.kt`, `app/src/main/kotlin/dev/pampa/pampai/assist/PampaiAssistHost.kt`,
  `app/src/test/kotlin/dev/pampa/pampai/DataStartupWiringTest.kt`, `app/src/test/kotlin/dev/pampa/pampai/assist/PampaiAssistHostTest.kt`,
  `app/src/test/kotlin/dev/pampa/pampai/assist/AssistTestApp.kt`

### Docs
- `docs/piano-4.0/F19-report.md` (questo rapporto)

Immutati e verificati: `engine/`, `engine.properties`, `docs/piano-4.0/piano.md`, ogni `AndroidManifest.xml`, `7.json`..`12.json`.

---

## 3. Cosa e' coperto e come

### A. Room v12 → v13
- `AssistImportedThreadEntity` / `AssistImportedThreadDao` (`db/AssistImportedThreads.kt`): PK `(owner, externalId)`,
  FK `chatId → assist_chats(chatId) ON DELETE CASCADE`, `Index(chatId, unique = true)`, `title`, `createdAtMillis`,
  `updatedAtMillis`, `turnsJson`; `get`, `byChatId`, `byOwner`, `@Upsert upsert`, `delete`, `deleteByChatId`;
  `toString()` con le sole ore (SEC-35).
- `PAMPAI_DB_VERSION = 13`, `AutoMigration(from = 12, to = 13)`, `13.json` esportato da KSP con la build.
- **Prova:** `Migration12To13Test` (righe inventate in `conversations`, `messages`, `assist_history`, `assist_chats`,
  `assist_chat_turns`, `assist_pending_deletes`, `usage_events`, `dictation_receipts` intatte; PK, indice unico, FK
  `CASCADE` letti da `PRAGMA`; cascata in SQL e via Room; `@Upsert` via DAO senza duplicati; identityHash + SHA-256 di
  `7.json`..`12.json`; `13.json` con la tabella), `MigrationsTest` fino a `12 → 13`.

### B. `PampaiAssistChatImporter` e guardia delle revoche
- `assist/imports/PampaiAssistChatImporter.kt` (`@Singleton`, `@Inject` con il solo `AssistChatStore`).
- `AssistChatStore.runImportWrite(owner)`: `ensureUsable()` (PA-22, altrimenti `IllegalStateException`), lo stesso
  `synchronized(this)` di `put`/`appendTurn`/revoche, rifiuto con `revoking[owner] > 0`, `clearingOwner[owner] > 0` o
  `clearingAll > 0` (senza guardare `gates[owner]`), poi `db.withTransaction`. Contatori `beginOwnerClear`/`endOwnerClear`,
  `beginAllClear`/`endAllClear` in `try/finally` dentro `AssistChatRepository.deleteAppChats` e `deleteAllChats`;
  `removeChat` toglie anche `assist_imported_threads` (in piu' della cascata).
- `AssistRevocationCoordinator.forgetApp`: il `try/finally` di `onBeginForgetChats`/`onEndForgetChats` ora copre
  `assistHost.forget`, `historyStore.deleteApp` **e** `onForgetChats`; l'ordine visibile dei passi non cambia.
- `saveComplete`: `Imported` per un filo nuovo (chat `assist_import`, `text`, `ready`, strumenti spenti, `untrusted = false`,
  turni `OriginApp` senza dedup, filo con `turnsJson` integrale); con un filo gia' presente: `canReplace && !turni PampAI`
  → sostituisce turni e riga (`@Upsert`, conservando `chatId`, strumenti, modello, `untrusted`, `sourceKind`), altrimenti
  `alreadyCovered` → `AlreadyImported` senza toccare niente, altrimenti `Conflict`. `turnsJson` illeggibile → lancia.
- `pairImportTurns` (coppie `U+A`, `U` orfano o di fila, `A` orfano in testa/in mezzo/in coda, doppioni identici
  conservati) e `normalizeImportOutcome` (`null`/vuoto/`done`/`ok`/`completed`/`success` → `done`, il resto minuscolo);
  titolo della chat dalla prima domanda se il filo non ne ha (il filo tiene `""`).
- `AssistExecutor.TextChatPlan.toConversation`: turno con sola domanda → `messages = [User(q)]`, con sola risposta →
  `messages = [Assistant(a)]`, vuoto → saltato.
- **Prova:** `AssistChatImportEndToEndTest` (16 prove), che passa da `AiAssistClient.importChats` vero →
  `ContentProviderClient` di Robolectric → un provider-filo di prova (perde, inghiotte o manomette un blocco) →
  `AiAssistHostProvider.call` dell'engine → `AiAssistHost.importChats` → `AiAssistImportInbox` → importer su Room WAL:
  `negotiate` (`assist_import`, `import.version = 1`; senza archivio niente import e `import_unsupported`), import singolo
  e a lotti con `confirmedIds` per filo, idempotenza (re-invio, risposta persa dopo il commit con ritentativo del client,
  commit avvenuto da un'altra strada), estensione e correzione legittime (stesso `chatId`, strumenti e modello
  conservati, vecchio prefisso `AlreadyImported`), tre conflitti (`createdAt` diverso, stantio divergente, piu' corto e
  piu' nuovo) a dati intatti, protezione dei turni `OriginPampai`, 136 turni Unicode/emoji in piu' blocchi (> 256 KB,
  ogni blocco ≤ 256 KB), manomissione SHA-256 (`invalid_chunk`) e buco fra i blocchi (`Incomplete`) senza righe
  parziali, doppioni e orfani e «Continua in PampAI» (storia al modello senza `User("")`/`Assistant("")`, turno
  `timeout` escluso, nuovo turno `OriginPampai`), namespace dal sistema (campi falsi nel JSON ignorati, stesso
  `externalId` da due app → due chat), tastiera/app estranea/app bloccata/firma diversa → `not_authorized` a zero righe,
  8 client e 8 fili Java in parallelo sullo stesso filo → una chat sola (1 `Imported`, 7 `AlreadyImported`), PA-22
  (dati freddi: `save_failed`, zero aperture del database, nessun dettaglio nel JSON; poi passa), riga corrotta che fa
  fallire solo il suo filo, guardie (`beginOwnerRevoke`, `beginOwnerClear`, `beginAllClear`), la finestra di
  «Dimentica l'app» (un import fra `forget` e la cancellazione non si conferma), pulizie (elimina, «Togli app»,
  «Dimentica l'app», «Svuota tutto») su `assist_chats`, `assist_chat_turns` e `assist_imported_threads` con le chat
  normali di PampAI e l'altra app intatte, e reimport pulito dopo ognuna.

### C. Provider
- `PampaiAssistHosting`: `importer: dagger.Lazy<PampaiAssistChatImporter>` nel costruttore `@Inject`,
  `(() -> AiAssistChatImporter)? = null` in quello `internal`, `val chatImporter` pigro.
- `AssistHostSource.assistChatImporter()` (default `null`), `PampaiApplication` e `PampaiAssistHost.chatImporter()`.
- **Prova:** `PampaiAssistHostTest` (+4: firma diversa → `SecurityException` su `negotiate` e `assist_import`;
  `negotiate` con `import.version = 1` e senza archivio niente; ClasseViva `imported` poi `already_imported` con un
  blocco costruito come il client, SHA-256 incluso; Fluid Weather, tastiera e app fuori tabella `not_authorized`),
  `DataStartupWiringTest.assistHostPartsDoNotOpenDb` con `PampaiAssistChatImporter` e `AssistImportedThreadDao`.

### D. UI
- `isImported` su `FromAppsFileChat` e `AssistFileChatUi`; titolo di ripiego «Chat importata».
- «Dalle app»: «N chat importate» nel sottotitolo e nel gruppo, card «Chat importata · N domande», conferme dedicate
  (`fromAppsWhat(..., importedChats)`), mai «file» quando ci sono solo chat importate.
- Pagina della chat: «Chat importata · <app>», avviso strumenti delle chat di testo (.4c), riga della domanda solo se c'e'.
- **Prova:** `AssistImportUiTest` (2 prove; `FromAppsScreen` e `AssistFileChatRoute` col ViewModel: nessun «file» in
  card, conferme e pagina, nessun componente dei file, turno `Assistant` orfano senza riga vuota, «Da ClasseViva
  Expressive» e «In PampAI», accensione strumenti a richiesta, elimina).

---

## 4. Test ed esiti

Tutto da `gradle-slots`, `--max-workers=2`, `-Ppampai.buildRoot=D:/pampai-build/f12-19`.

| Giro | Esito |
|---|---|
| Compilazione `:core-assistant`, `:feature-assistant`, `:app` (main + test) | PASS (`13.json` esportato) |
| Mirati (11 classi nei 3 moduli: 51 + 24 + 16) | 91 prove, **90 PASS, 1 FAIL**: `AssistImportUiTest.fromAppsShowsImportedChatWithoutFiles` (il sottotitolo di `FluidScreen` compare due volte: `onNodeWithText` → `onAllNodesWithText(...).onFirst()`, corretto nella prova) |
| Suite completa `:app` | **109/109 PASS** |
| Suite completa `:feature-assistant` | 184 prove, **183 PASS, 1 FAIL**: `AssistFileChatUiTest.changePagesShowsInfoNotError` (prova di .4b, verde nel giro mirato con lo stesso codice) |
| Rigiro `AssistFileChatUiTest` | **19/19 PASS** |
| Suite completa `:core-assistant` | **886/886 PASS** |

Totale suite complete: **1.179 prove** (886 + 184 + 109), 1.178 al primo giro, l'unica caduta verde al rigiro.

Le classi richieste dal brief, nell'ultimo giro: `AssistChatImportEndToEndTest` 16/16, `Migration12To13Test` 2/2,
`MigrationsTest` 4/4, `Migration11To12Test` 2/2, `AssistRevocationTest` 13/13, `AssistTextChatEndToEndTest` 14/14,
`AssistFileChatEndToEndTest` 6/6, `AssistImportUiTest` 2/2, `AssistTextChatUiTest` 3/3, `AssistFileChatUiTest` 19/19
(al rigiro), `PampaiAssistHostTest` 8/8, `DataStartupWiringTest` 8/8. Tutti i nomi `@Test` nuovi sotto i 50 caratteri
(il piu' lungo 37).

**La caduta di `changePagesShowsInfoNotError`**: la prova tocca la pillola delle pagine e cerca l'avviso subito dopo
`waitForIdle()`, ma lo stato del ViewModel passa da `flowOn(Dispatchers.IO)`, che l'attesa di Compose non segue: sotto
carico (PC con molte build in parallelo) l'avviso arriva dopo l'asserzione. Non tocca il codice di .19 (l'avviso e la
pillola sono delle chat dei file); segnalata come fragile, non corretta perche' fuori dai file del brief.

---

## 5. Scostamenti e decisioni tecniche

- **Due test di `.4c` toccati per forza**: `AssistTextChatEndToEndTest` costruisce il costruttore `@Inject` di
  `PampaiAssistHosting` con argomenti nominati, che ora ha il parametro obbligatorio `importer` (richiesto dal brief):
  aggiunto `importer = dagger.Lazy { … }` nelle due costruzioni (nella prova PA-22 anche lui conta fra le dipendenze
  pigre non toccate). `Migration11To12Test` fissava `PAMPAI_DB_VERSION == 12`: ora `>= 12`, come gia' fatto per le
  migrazioni precedenti.
- **`forgetApp`**: invece di spostare `onForgetChats` dentro il vecchio `finally`, il `try/finally` di
  `onEndForgetChats` avvolge `forget` → `endForget` della cronologia → `deleteApp` → `onForgetChats`. L'ordine dei
  passi visibili resta lo stesso; in piu' un errore di `historyStore.endForget` non salta piu' `onEndForgetChats`.
  `AssistRevocationTest` 13/13 verde.
- **Titolo**: per un filo senza titolo la chat prende la prima domanda dell'utente ripulita (`AiAssistRedaction.scrub`
  + `AssistChatTitle.derive`, come le chat di testo di .4c); il titolo del filo resta `""` in `assist_imported_threads`.
- **`turnsJson`**: il ruolo e' scritto `user`/`assistant` da PampAI (il `wire` del ruolo nell'engine e' `internal`);
  campi `null` assenti; la decodifica e' severa e lancia (mai perdita silenziosa).
- **Risposta persa dopo il commit**: la prova la fa davvero (il filo di prova lancia dopo la risposta `imported`, il
  client dell'engine riprova da capo e riceve `already_imported`).
- **`assist_import` nell'app di prova di `:app`**: `AssistTestApp` usa `InMemoryAiAssistChatImporter` dell'engine (il
  costruttore di `AssistChatStore` e' `internal` a `:core-assistant`); l'archivio vero e' provato end-to-end in
  `:core-assistant`.

## 6. Difetti dell'engine e richieste all'orchestratore

- Nessun difetto dell'engine trovato. Nota: `AiAssistHost.importChats`, `AiAssistHostProvider.dispatchImportOrNegotiate`
  e `AiAssistImportProtocol` sono `internal`, quindi le prove di PampAI passano dal provider (Robolectric) e costruiscono
  a mano il blocco dove serve (`PampaiAssistHostTest`); un helper pubblico nei `testFixtures` dell'engine (come
  `AiAssistHostFixtures`) renderebbe piu' semplici le prove degli ospiti.

## 7. Non verificato

- Il passo sul dispositivo (§ 5 del brief: Tab S9, migrazione in-place v12 → v13, seed, schermate, smoke `prova` R8)
  non e' parte di questa consegna: va prenotato dall'orchestratore dopo la review.
- Nessuna build `debug`/`prova` firmata (il worktree non ha `local.properties`, che non ho letto ne' copiato).

## 8. Risorse

- Nessun dispositivo o emulatore preso. Build solo via `gradle-slots` (`--max-workers=2`,
  `-Ppampai.buildRoot=D:/pampai-build/f12-19`).
