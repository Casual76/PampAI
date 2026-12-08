# F12.pampai.4b — «File e chat · Archive» (protocollo 4, Room v11) · report

- **Ramo:** `f12/4b-file-chat`, partito da `origin/main` `065d62c` (merge di `.4a2` + `F4b-brief.md`), **Fluid Engine R34
  `31ca700`** (sottomodulo `engine/` fermo, `engine.properties` intatto).
- **Ambiente:** VM Cloud Linux (`/home/builder/PampAI`), tutte le build via `gradle-slots`, una alla volta,
  `--max-workers=2`, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `--rerun` dopo ogni task di test.
- **Implementatore:** Claude Opus 5.5 (effort `xhigh`).
- **Schema Room:** **v10 → v11** (`AutoMigration(from = 10, to = 11)`, solo tabelle nuove), `11.json` esportato
  (`identityHash 7d02b32b19f4ec27e445615b9946cfe1`); `7.json`, `8.json`, `9.json`, `10.json` byte-identici a `origin/main`.
- **Stato in breve:** tutti i requisiti 1–8 di [F4b-brief.md](F4b-brief.md) implementati e provati con TDD (rosso
  verificato e committato prima del codice). Suite completa **verde: 1059 test su 157 XML freschi, 0 fallite, 0 errori,
  0 saltate, 0 stale**. `:app:assembleDebug`, `:app:assembleProva` (R8 `minifyProvaWithR8` + `lintVitalProva`) e
  `:app:processReleaseManifest` riusciti (R8 `minifyProvaWithR8` e `lintVitalProva` puliti, § 7). Ramo pushato su `origin/f12/4b-file-chat` (mai `main`, nessuna pubblicazione).
- **Correzioni giro 1 (`L1–L12`, § 11):** le 12 correzioni del brief [F4b-correzioni-brief.md](F4b-correzioni-brief.md)
  fatte con TDD (prove rosse committate prima, poi core e UI). Suite completa **verde: 1096 test su 158 XML freschi, 0
  fallite, 0 errori, 0 saltate, 0 stale**; `assembleDebug`, `assembleProva` (R8 + `lintVitalProva`) e
  `processReleaseManifest` riusciti; `engine/`, `engine.properties` e `7..11.json` invariati.

---

## 1. Commit sul ramo `f12/4b-file-chat`

| Commit | Contenuto |
|---|---|
| `81ea110` | **Prove rosse + scheletri API.** `Migration10To11Test`, `PdfBoxAssistPdfPagesTest`, `PampaiAssistFileStorageTest`, `PampaiAssistFileModelsTest`, `AssistFileChatEndToEndTest`, `AssistFileContinuationAndExpiryTest` (+ `AssistFileTestKit`), `AssistFileChatUiTest`; `MigrationsTest` (passo 10→11), `Migration9To10Test` (versione `>= 10`), `AssistManifestTest` (`ASSIST_HOST = 4`), `EntryHomeTest`. Scheletri con `TODO` delle classi nuove; entità senza annotazioni Room (cosi' `10.json` non poteva cambiare). |
| `15b64d5` | **Core + Room v11 (`:core-assistant`).** Entità e DAO (`AssistChats.kt`), `PAMPAI_DB_VERSION = 11` + `AutoMigration(10, 11)` + `11.json`; `AssistChatStore`, `PampaiAssistFileStorage`, `PdfBoxAssistPdfPages`, `PampaiAssistFileModels`, `AssistChatRepository`, `AssistFileTurns`, `AssistFileChatService`, `AssistFileCleanup` + `AssistFileCleanupStartupStep` (order 35) + `AssistFileCleanupWorker`; `AssistExecutor` con le chat dei file; `PampaiAssistHosting` con `files = AiAssistFileHost(...)`; `AssistRevocationCoordinator` con `onForgetChats = deleteAppChats`. Correzioni di prove: chiave del filo `assist_chat` (`file: present/expired`), parametro nuovo del costruttore `@Inject` in `AssistRevocationTest`. |
| `fb1b80a` | **UI + app (`:feature-assistant`, `:app`).** `AssistFileChatRoute`/`Screen`, `AssistFileChatViewModel`, `AssistChatLinkViewModel`, mappature in `AssistFileChatModels.kt`; `FromAppsRoute`/`FromAppsViewModel` con le chat dei file; `PampaiRoot` (rotta `assist-chat/{chatId}`, `OPEN_ASSIST_CHAT`); manifest `ASSIST_HOST = 4`; `PampaiApplication` accoda il lavoro giornaliero della pulizia. Correzioni di prove: `useUnmergedTree` per il segno nella card, `hasSetTextAction` per il compositore, parametro nuovo in `AssistViewModelsTest`. |
| *(questo commit)* | `docs/piano-4.0/F4b-report.md`. |

---

## 2. Verifica del rosso (prima dell'implementazione)

Su `81ea110`, `gradle-slots` `pampai-f4b-red-1` (FAIL atteso, compilazione riuscita):
- **`:core-assistant`:** 28/34 rosse. `Migration10To11Test` 2/2 (`11.json` assente, `PAMPAI_DB_VERSION == 10`),
  `MigrationsTest` 1/4 (passo 10→11), `PdfBoxAssistPdfPagesTest` 3/3, `PampaiAssistFileStorageTest` 5/5,
  `PampaiAssistFileModelsTest` 4/4, `AssistFileContinuationAndExpiryTest` 8/8 (`NotImplementedError`),
  `AssistFileChatEndToEndTest` 5/6 (`assist_ask` 4 rifiutata `failed`; `negotiatesProtocol4AndScopeFiles` era gia' verde
  perche' lo scheletro passava gia' `files` all'ospite). `Migration9To10Test` 2/2 verdi (invariante).
- **`:feature-assistant`:** 8/11 rosse (`AssistFileChatUiTest` 8/8; `EntryHomeTest` 3/3 verdi, invariante).
- **`:app`:** 1/4 rossa (`AssistManifestTest.hostProviderInMainProcess`: `expected:<4> but was:<3>`).

---

## 3. Copertura dei requisiti

| # | Requisito del brief | Implementazione | Prove |
|---|---|---|---|
| 1 | Room v10 → v11, solo aggiunte: `assist_chats` (record + metadati `.4b/.4c/.19`, `toolsEnabled` spento di serie), `assist_chat_turns` (FK CASCADE, `fence`), `assist_pending_deletes` | `db/AssistChats.kt` (entità, `AssistChatDao`), `PampaiDatabase.kt`, `11.json`. Aggiunti rispetto al brief: `assist_chats.lastRequestId` (`AiAssistChatLast.requestId`, R6-C2, per mappare il record fedelmente) e `assist_chat_turns.requestId` (diagnosi). `@Upsert` sulla chat: un `INSERT OR REPLACE` cancellerebbe i turni per la cascata (trovato dalle prove, vedi § 6) | `Migration10To11Test` (2), `MigrationsTest` (4) |
| 2 | `PampaiAssistFileStorage` in `filesDir/assist_attachments/` (`tmp/`, `kept/`), nomi base64url a caso, `keep` con copia+sync+verifica, `delete` stretta (path traversal → `IOException`), fallimento → `assist_pending_deletes` + `IOException`, `retryPendingDeletes`, `sweepOrphans` con grazia, `cleanTemps` | `assist/files/PampaiAssistFileStorage.kt` (grazia 10 min sugli orfani), coda in `AssistChatStore` (`AssistPendingDeletes`) | `PampaiAssistFileStorageTest` (5, riavvio con database chiuso e riaperto), `AssistFileContinuationAndExpiryTest.failedDeleteResumesAfterRestart` |
| 3 | `PdfBoxAssistPdfPages` (pdfbox-android 2.0.27 gia' presente), init una volta thread-safe, `count` con `setupTempFileOnly`, `keep` con `Splitter` su `.part` + rinomina, validazione, PDF rovinato → `IOException`; lettore `AiAssistContentFileReader` | `assist/files/PdfBoxAssistPdfPages.kt`; il lettore dell'engine in `PampaiAssistHosting` | `PdfBoxAssistPdfPagesTest` (3: 12 pagine → 3..6 con larghezze e testo; intervalli fuori; PDF rovinato e vuoto), `AssistFileChatEndToEndTest.corruptPdfIsUnreadableWithoutCrash` (`file_unreadable`, nessuna chiamata al modello, nessuna chat rimasta) |
| 4 | `PampaiAssistFileModels` con `AiFileReading.of`, `fileTextChars`, `AiFileCost.of`, `forModel`; modello della chat se valido e ammesso da FreeOnly, altrimenti profondo del primo verificato nell'ordine; null senza servizi | `assist/files/PampaiAssistFileModels.kt` (`choose`, `Choice`); `officeVerified = false`, nessun «Supporto visivo» | `PampaiAssistFileModelsTest` (4) |
| 5 | `AssistChatStore` (put in transazione che conserva i metadati PampAI), `deleteChat` (attende `chatQueue.withChat`, copia subito, riga + turni), `deleteAppChats` cablato in `forgetApp` e `clearAppHistory`, mai le `conversations`; `renewFileExpiry` | `assist/files/AssistChatStore.kt`, `assist/files/AssistChatRepository.kt` (+ `deleteAllChats` per «Svuota tutto»), `AssistRevocationCoordinator.kt` | `AssistFileContinuationAndExpiryTest.deletesCopiesAndTurnsAtOnce` (elimina chat, «Togli la cronologia», «Dimentica l'app», «Svuota tutto», chat normali intatte) |
| 6 | Esecuzione protocollo 4: storia dai turni con `Exchange.fence` (promessa 7), file a ogni domanda (originale con `nativeDocuments` e `fileTokens`, testo tagliato a `textChars` in `<file-…>`, intro come dato, mai doppia cornice), dall'app `ToolsNone` + `strictToolExecution` + zero ricordi + zero dopo-turno + budget/spesa/FreeOnly/`SpendFence`/`callerApp`, turno salvato; «Continua in PampAI» via `host.chatQueue`, `formFor`, rinnovo del termine, strumenti spenti di serie (bloccati sulle non fidate), niente ricordi | `AssistExecutor.kt` (`fileChatPlan`, `saveTurn`, `correctFileTokens`, `fileProvidersFor`), `assist/files/AssistFileChatService.kt`, `AssistFileTurns.kt` | `AssistFileChatEndToEndTest` (6), `AssistFileContinuationAndExpiryTest.pampaiQuestionsQueueToolsOff`, `.incompatibleModelBlocksBeforeModel`, `.pampaiRulesSayWrittenInPampai` |
| 7 | `AssistFileCleanupStartupStep` (`order = 35`, `once = false`, mai blocca l'avvio) e `AssistFileCleanupWorker` (24 h, `KEEP`): `sweepFiles`, `retryPendingDeletes`, `sweepOrphans`; rispetta le chat occupate | `assist/files/AssistFileCleanup.kt`, `DataStartupModule` in `DataStartup.kt`, `PampaiApplication.kt` (accodato dopo l'avvio dei dati) | `AssistFileContinuationAndExpiryTest.copyExpiresThirtyDaysAfterLastAsk`, `.busyChatKeepsCopyUntilFree`, `.cleanupWorkerSweepsExpiredCopies`, `.failedDeleteResumesAfterRestart`; `DataStartupWiringTest` (6) |
| 8 | Manifest `ASSIST_HOST = 4`; `files = AiAssistFileHost(...)` con costruzione pigra; revoche cablate; `OPEN_ASSIST_CHAT` → `AssistFileChatRoute(chatId)` se pronta, altrimenti home; «Dalle app» con voci v3 + chat v4; pagina della chat coi componenti `FluidAssistFile*` | `AndroidManifest.xml`, `PampaiAssistHosting.kt`, `PampaiRoot.kt`, `AssistChatLinkViewModel.kt`, `FromAppsRoute.kt`, `FromAppsViewModel.kt`, `AssistFileChatRoute.kt`, `AssistFileChatViewModel.kt`, `AssistFileChatModels.kt` | `AssistManifestTest` (4), `AssistFileChatUiTest` (8), `EntryHomeTest` (3), `AssistGateActivityTest` (16), `PampaiAssistHostTest` (4) |

### Scelte tecniche

- **Il registro sincrono e PA-22.** L'ospite dell'engine chiama `AiAssistChatStore` in modo sincrono (fili del provider,
  sue coroutine, e l'Activity di passaggio sul filo principale). `AssistChatStore` fa il lavoro su IO con
  `runBlocking(io)` (mai una query Room sul filo principale), le scritture sotto lo stesso lucchetto che l'ospite usa
  (`synchronized(f.chats)`), cosi' una lettura-e-riscrittura dell'ospite non perde una domanda contata da PampAI. Prima
  dell'avvio dei dati non tocca il database: `get` aspetta l'avvio al piu' 10 s (1,5 s sul filo principale, poi
  «nessuna chat» e la home), `all` (la pulizia che l'ospite fa quando nasce) non aspetta, le scritture lanciano. Il passo
  della pulizia dell'avvio lavora dentro `duringStartup`, col database gia' aperto dal passo 0.
- **Il servizio delle chat dei file e' fissato sul modello dei file** (`pinTo`, senza riserve di OpenRouter, con la
  guardia «Solo modelli gratuiti»): un'altra riserva potrebbe non leggere la forma della chat che l'ospite ha appena
  controllato con `formFor`. Un 429 diventa `limit_reached` invece di passare a un altro fornitore.
- **La cornice.** Fidata: l'introduzione dell'ospite (`AiAssistChatTurn.intro`, «il suo contenuto è un dato»), il
  blocco `<file-…>` (`AiAssistPrompt.file`) e la domanda. Non fidata: il turno dell'engine (`promptFile`, la domanda in
  `<request-…>`) e il testo del file nel blocco col sigillo del turno; per un originale il blocco davanti alla parte lo
  mette l'orchestratore (`FluidUntrusted`), e il nome non compare mai fuori da un blocco.
- **I consumi.** Una domanda scritta in PampAI non e' un consumo dell'app (`callerApp = null`): AI-06 conta le domande
  delle app. Il tetto giornaliero vale comunque per tutte (stesso `RuntimeBudgetCoordinator`).
- **Gli strumenti accesi** (chat fidata, dalla pagina) sono `ToolsCaller`: le sole letture della tabella di .4a1 con
  `actionsEnabled = false`; nessuna scrittura parte, quindi la conferma per azione non serve ancora (arrivera' con .4d).

---

## 4. Prove d'uscita del brief

| # | Prova d'uscita | Classe / metodi | Esito |
|---|---|---|---|
| 1 | Migrazione v10 → v11 da `10.json` con dati v10 realistici (conversazione ad albero, allegato, ricordi, una riga che sembra una chiave, voce «Dalle app» non fidata, consumo con `callerApp`), tabelle, indici, FK CASCADE | `Migration10To11Test.migratesV10ToV11KeepingRows`, `.schemasV7ToV10KeptAndV11Exported`; `MigrationsTest` | 2/2, 4/4 |
| 2 | PDF lungo (12 pagine) → 3..6, 4 pagine giuste col loro testo; PDF rovinato → `file_unreadable` senza crash | `PdfBoxAssistPdfPagesTest` (3); `AssistFileChatEndToEndTest.longPdfPagesThreeToSixSavedWithTurn`, `.corruptPdfIsUnreadableWithoutCrash` | 3/3, 2/2 |
| 3 | Nomi a caso, path traversal, cancellazione fallita che lancia + coda + ripresa anche dopo un riavvio con un archivio nuovo, `sweepOrphans`, `cleanTemps` | `PampaiAssistFileStorageTest` (5) | 5/5 |
| 4 | Protocollo 4 attraverso `AiAssistHost`: `negotiate` 4, `assist_scope` col blocco `files`, `assist_ask` 4 con PDF tagliato e con testo, `assist_chats` + `assist_chat_turns`, zero strumenti, zero ricordi personali (PA-21), zero estrazione dopo il turno (una sola chiamata al modello, nessun ricordo nuovo), non fidata marcata nei turni dopo con `Exchange.fence` (il sigillo vecchio sparisce, `<request-sigillo-nuovo>` c'e'), tetto di spesa al 100% (`limit_reached`, zero chiamate HTTP, turno salvato con l'esito) | `AssistFileChatEndToEndTest` (6) | 6/6 |
| 5 | Continuazione via `chatQueue` (due domande concorrenti, una alla volta, «In coda»), strumenti spenti di serie e bloccati su `untrusted` (col segno `FluidUntrusted`); modello incompatibile (`file_needs_text`, `file_no_reader`, `file_pages`, anche dall'app); 30 giorni con orologio finto (giorno 29 intatta, rinnovo da PampAI, giorno 59+ tolta, chat leggibile e continuabile senza allegato); cancellazione fallita + riavvio; chat occupata; worker; revoche immediate senza toccare le chat normali | `AssistFileContinuationAndExpiryTest` (9) | 9/9 |
| 6 | `FromAppsRoute` v3 + v4; `AssistFileChatRoute` con `FluidAssistFileDisclosure`, `FluidAssistPagesPill`, `FluidAssistToolsNotice` (spento di serie, bloccato su `untrusted`), `FluidAssistFileModelSwitch`, «Da `<app>`» / «In PampAI», `fileExpired`, compositore e fila; navigazione `OPEN_ASSIST_CHAT` | `AssistFileChatUiTest` (8), `EntryHomeTest` (3) | 8/8, 3/3 |
| 7 | Suite completa e build | § 5 e § 7 | vedi sotto |

---

## 5. Conteggi XML (letti direttamente da `*/build/test-results/testDebugUnitTest/TEST-*.xml`)

Build `pampai-f4b-final-tests` (`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun
:app:testDebugUnitTest --rerun --continue --max-workers=2`), PASS in 243 s, dopo l'ultimo commit di codice `fb1b80a`
(19:52:37); XML scritti alle 19:56.

| Modulo | XML | Test | Fallite | Errori | Saltate | Stale |
|---|---:|---:|---:|---:|---:|---:|
| `:core-assistant` | 110 | 791 | 0 | 0 | 0 | 0 |
| `:feature-assistant` | 34 | 168 | 0 | 0 | 0 | 0 |
| `:app` | 13 | 100 | 0 | 0 | 0 | 0 |
| **Totale** | **157** | **1059** | **0** | **0** | **0** | **0** |

Classi nuove: `Migration10To11Test` 2, `PdfBoxAssistPdfPagesTest` 3, `PampaiAssistFileStorageTest` 5,
`PampaiAssistFileModelsTest` 4, `AssistFileChatEndToEndTest` 6, `AssistFileContinuationAndExpiryTest` 9,
`AssistFileChatUiTest` 8 (**37 test nuovi, 7 classi nuove**). Tutti i nomi dei metodi nuovi sono sotto i 50 caratteri
(il piu' lungo: `longPdfPagesThreeToSixSavedWithTurn`, 35).

Fallimenti incontrati durante il verde (tutti risolti, nessuno rimasto): `fsync` che fallisce sul filesystem temporaneo
di Robolectric (reso un tentativo: l'atomicita' sta nella rinomina), `INSERT OR REPLACE` che cancellava i turni per la
cascata (→ `@Upsert`), due prove che leggevano `filePresent` invece della chiave vera del filo `file`, un nodo da
cercare nell'albero non fuso, una chiamata a `runCatching` nel costruttore delegato.

---

## 6. Il contratto `untrustedContract = 1` nelle chat dei file

| Promessa | Come la rispetta `.4b` | Prova |
|---|---|---|
| 1 · `call.rules.registry` prima di `TracedTool` | invariata (`AssistCatalog`); dall'app `ToolsNone` → catalogo vuoto | `AssistFileChatEndToEndTest` (`request.tools` vuoto) |
| 2 · il turno dell'engine e il file con `prompt.file` | `AiAssistWriting.turn(call)` + `AiAssistPrompt.file(name, text)` col sigillo del turno; mai una cornice in piu' | `.untrustedStaysMarkedAndRefences`, `.textFormChatReadsLocalCopyOnly` |
| 3 · tutto dentro `execute` | invariato; per «Continua in PampAI» il servizio mette `FluidUntrusted` nel contesto come fa l'ospite | `.untrustedStaysMarkedAndRefences`, `AssistFileContinuationAndExpiryTest.pampaiQuestionsQueueToolsOff` |
| 4 · `untrusted` salvato | `assist_chats.untrusted` (non torna mai indietro, anche se una voce vecchia arriva dopo) e `assist_chat_turns.untrusted` | idem |
| 5 · `TracedTool` come `AiToolWrapper` | invariato (.4a1) | `AssistToolTableTest` |
| 6 · niente rete nei lettori e nei ripieghi | il file si legge dalla copia locale (la domanda dopo non riapre l'indirizzo dell'app), `attachmentFallback = null`; pagine in testo semplice | `.textFormChatReadsLocalCopyOnly` (`reader.opened` invariato) |
| 7 · `Exchange.fence` salvato e rimesso | `assist_chat_turns.fence`; la storia ricostruita rimette `<request-sigillo>` e `Exchange.fence`, l'orchestratore rifa' i blocchi col sigillo nuovo | `.untrustedStaysMarkedAndRefences` |

---

## 7. Build degli APK e integrita'

- `:app:assembleDebug :app:assembleProva :app:processReleaseManifest --max-workers=2` (`pampai-f4b-assemble`):
  **PASS in 358 s** (picco RAM 6,8 GB). Eseguiti e riusciti `:app:minifyProvaWithR8` (R8 completo) e
  `:app:lintVitalProva` (puliti), prodotti `app/build/outputs/apk/debug/app-debug.apk` e
  `app/build/outputs/apk/prova/app-prova.apk`; nel manifest fuso di `release` (`processReleaseManifest`) il provider
  ha `dev.antigravity.fluidengine.ai.ASSIST_HOST = 4`. Il lavoro periodico nuovo (`AssistFileCleanupWorker`) si crea per
  riflessione col costruttore `(Context, WorkerParameters)`, che le regole di WorkManager tengono sotto R8.
- `git diff origin/main -- engine engine.properties`: **vuoto** (`engine/` a `31ca700a22961fd754039b8b94b7e4f98695a6f6`).
- `git diff origin/main --` `7.json` `8.json` `9.json` `10.json`: **vuoti** (byte-identici); `11.json` nuovo.
- `local.properties` mai letto ne' stampato; nessuna chiave vera, nessun prefisso `gsk_`/`AIza`/`sk-or-` nelle prove
  (chiave finta `chiave-di-prova`, dati inventati e riconoscibili).
- SEC-35: nessun log con nomi di file, `chatId`, percorsi o testi; `toString()` delle entita' senza nome ne' percorso;
  la pulizia scrive solo il tipo dell'errore.

---

## 8. Scostamenti, limiti e cose non verificate

- **Lettore degli indirizzi nelle prove:** l'end-to-end usa un lettore finto (`FakeArchiveReader`) al posto di
  `AiAssistContentFileReader` (in produzione c'e' quello dell'engine): Robolectric non ha l'app Archive col suo provider.
  La prova con l'app vera e' quella del piano: **sull'emulatore con la build di sviluppo di Archive, dopo l'ok del suo
  thread** — non fatta qui (niente emulatore sulla VM, e il brief non lo assegna).
- **`FluidAssistFileModelSwitch`** si mostra senza il nome del modello (variante anonima con «chiedi da `<app>`»): il
  «Torna a `<modello>`» richiede la scelta del modello per chat, che `.9` mostra; i dati ci sono gia'
  (`assist_chats.selectedProvider/selectedModel`, `AssistChatStore.setSelectedModel`, rispettati da
  `PampaiAssistFileModels`), manca solo il selettore.
- **La pillola delle pagine** in PampAI non cambia le pagine (le sceglie l'app quando manda il file): «cambia» spiega di
  chiedere dall'app.
- **Strumenti accesi** in una chat fidata: solo letture (`actionsEnabled = false`), quindi nessuna conferma per azione
  ancora; arriva con `.4d`.
- **`fileTokens` corretto** col numero vero del fornitore dopo la prima risposta (`AiFileTokens.corrected`) quando il
  fornitore lo dice; nelle prove il fornitore finto non lo dice, quindi resta la stima dell'engine.
- **APK firmato:** `pampa.jks` non e' sulla VM; l'APK finale firmato si fa in locale.

## 9. Difetti o richieste all'engine

Nessun difetto bloccante. Una nota per il thread dell'engine: `AiAssistChatQueue.tryWithChat` e' `internal`, quindi la
pulizia di PampAI passa da `host.sweepFiles` (che la usa) e non puo' saltare da se' una chat occupata in altre pulizie;
non serve oggi.

## 10. Risorse

Nessun dispositivo o emulatore usato; nessuna build lasciata in coda.

---

## 11. Correzioni giro 1 (`L1–L12`)

Brief: [F4b-correzioni-brief.md](F4b-correzioni-brief.md), dall'unione delle critiche indipendenti
[F4b-critica-sol.md](revisioni/F4b-critica-sol.md) e [F4b-critica-neon.md](revisioni/F4b-critica-neon.md). Base `d64553d`,
stessa VM e stesse regole (`gradle-slots`, una build alla volta, `--max-workers=2`,
`JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `--rerun` dopo ogni task di test). **Nessun cambio di schema**:
solo query DAO nuove (`countQuestion`, `expireFile`, `turnSeq`), che non toccano l'export di Room (`11.json` invariato).

### 11.1 Commit

| Commit | Contenuto |
|---|---|
| `4056751` | **Prove rosse `L1–L12`** + scheletri API **senza comportamento** (firme vuote o inerti, perche' le prove compilino): metodi della guardia in `AssistChatStore` (`beginOwnerRevoke`, `endOwnerRevoke`, `advanceOwnerGeneration`, `advanceAllGeneration`, che non facevano niente), `AssistGateHandoff` (`claim` sempre null), `AssistFileChatService` con `choose` al posto di `capabilities` (stesso comportamento: la doppia decisione restava), `Outcome.PersistenceFailed` mai prodotto, parametri UI non usati (`now`, `notice`, `modelName`, `keepDays`, `sent`, `homeEntry` che restituiva tutto). Sostituita la prova tautologica `pagesKeptForPdfChatAreShown` con `keptCopyHoldsOnlyChosenPages`. `corruptPdfIsUnreadableWithoutCrash` ora aspetta la pulizia della chat in attesa, che l'ospite fa subito **dopo** aver dato la fine all'app (`finish` → `recordChat`): correva contro di lei e in un giro e' caduta. |
| `e39e936` | **Correzioni core `L2–L10`** (`:core-assistant`). |
| `b053b2d` | **Correzioni UI e cancello `L1`, `L7`, `L11`** (`:feature-assistant`, `:app`), con due ritocchi alle prove (vedi 11.2). |
| *(questo commit)* | Questa sezione. |

### 11.2 Verifica del rosso

Su `4056751` (prima di ogni correzione), tutte via `gradle-slots`:

| Lotto | Modulo | Classi | Test | Rosse | Note |
|---|---|---:|---:|---:|---|
| `pampai-f4b-l-red-1` | `:app` | 3 | 32 | **5** | `directAssistExtrasWithoutTicketGoHome`, `gateTicketIsOneShotAndExpires`, `assistExtrasReadAndRemoved` (il biglietto non si toglieva), `gateHandsMainActivityATicket`, `il worker delle copie non apre il database` |
| `pampai-f4b-l-red-3` | `:core-assistant` | 6 | 52 | **28** | `AssistFileFixesTest` 19/19, `PdfBoxAssistPdfPagesTest` 3, `PampaiAssistFileModelsTest` 2, `PampaiAssistFileStorageTest` 1, `AssistFileContinuationAndExpiryTest` 2 (`workerRetriesWithPendingDeletes`, `pampaiQuestionsQueueToolsOff` con `caller_only`); + `corruptPdfIsUnreadableWithoutCrash` per la corsa di cui sopra (non una prova nuova) |
| `pampai-f4b-l-red-5` | `:feature-assistant` | 1 | 16 | **8** | tutte le prove nuove di `AssistFileChatUiTest`; `deleteFromChatPopsOnlyOnce` fallisce sul doppio pop (`expected from-apps but was home`) |
| `pampai-f4b-l-red-6` | `:feature-assistant` | 1 | 16 | **8** | di nuovo rosse **senza** le correzioni UI (messe da parte) dopo i due ritocchi: `assistChatOpensDespiteHomeEffect` (nessuna navigazione) e `changePagesShowsInfoNotError` (nessun avviso) |

Ogni rossa e' rossa per il difetto che prova (letto dagli XML). I due ritocchi del commit `b053b2d`:
`assistChatOpensDespiteHomeEffect` sospende la ricerca della chat su un `CompletableDeferred` invece di `withContext(IO)`
(nell'ambiente delle prove Compose la ripresa dopo IO resta sul filo di IO e `NavController` la rifiuta: un artefatto
delle prove, nell'app l'effetto riprende sul filo principale); il ViewModel delle prove ha un orologio prima del termine
della copia inventata (con L11 la copia del 1970 risultava, giustamente, scaduta).

### 11.3 Esito `L1–L12`

| # | Correzione | Dove | Prove (verdi su `b053b2d`) | Esito |
|---|---|---|---|---|
| **L1** | La home riceve solo le sue richieste (`homeEntry`) ed `EntryRequestEffect` ignora quelle dell'assistenza: «Continua in PampAI» cerca la chat senza che la home la consumi. `AssistGateActivity` rilascia un **biglietto una tantum** in memoria (`AssistGateHandoff`: `UUID` a caso, 30 s, una volta sola) e `MainActivity` (esportata) apre la chat solo col biglietto e solo quella del biglietto; extra senza biglietto → home | `PampaiRoot.kt`, `AssistGateHandoff.kt`, `AssistGateActivity.kt`, `MainActivity.kt` | `AssistFileChatUiTest.assistChatOpensDespiteHomeEffect`; `MainEntryTest.directAssistExtrasWithoutTicketGoHome`, `.gateTicketIsOneShotAndExpires`, `.assistExtrasReadAndRemoved`, `.pendingEntrySurvivesRotationUntilConsumed`; `AssistGateActivityTest.gateHandsMainActivityATicket` | ✅ |
| **L2** | Guardia delle revoche nel registro (come K4, senza orologio): «Dimentica l'app» (`begin/endOwnerRevoke` nel coordinatore), «Togli la cronologia» e «Svuota tutto» (generazione minima per app/globale **sotto il lucchetto di `put`**, prima di leggere le chat da togliere). Un `put` di una chat tolta (anche la chat in attesa che la revoca ha fermato), di prima della revoca, durante la revoca o senza il si' di nuovo **non scrive** e toglie subito la copia (archivio pigro nel registro, coda P-15 se non va via). Generazione di una chat al suo primo `put` | `AssistChatStore.kt`, `AssistChatRepository.kt`, `AssistRevocationCoordinator.kt` | `AssistFileFixesTest.forgetDuringKeepDropsChatAndCopy`, `.clearHistoryDuringKeepDropsChat`, `.deleteAllDuringKeepDropsChat` (barriera dentro `keep`: chat assente, copie zero, modello mai chiamato) | ✅ |
| **L3** | Fail-closed sul taglio: l'esecutore conta le pagine della copia di un PDF tagliato e la rifiuta `file_unreadable` **prima del modello** se non sono quelle del taglio; PDF cifrati (anche con password vuota) illeggibili in `count`/`keep`; il taglio copia le pagine con `importPage` in un documento nuovo (niente dizionario info ne' XMP, niente log di PdfBox coi nomi delle chiavi, link/campi/catene senza rimandi alle pagine tolte); `.part` tolto in `finally` con qualunque errore, anche un `Error` | `AssistExecutor.kt`, `AssistFileTurns.kt`, `PdfBoxAssistPdfPages.kt` | `AssistFileFixesTest.uncutPdfIsUnreadableBeforeModel` (0 chiamate HTTP, anche da PampAI); `PdfBoxAssistPdfPagesTest.encryptedPdfIsUnreadable`, `.partRemovedWhenSaveThrowsError`, `.cutCopyDropsPdfMetadata` (`ShadowLog` senza il nome della chiave); `AssistFileContinuationAndExpiryTest.keptCopyHoldsOnlyChosenPages` | ✅ |
| **L4** | `last` non torna indietro: in `put` (fine tarda dell'ospite) e in `recordQuestion` vale l'ordine dei turni (`seq` per `requestId`), poi l'ora; la domanda si conta comunque. La `last` delle domande di PampAI e' redatta (`AiAssistRedaction.scrub` su domanda **e** risposta) | `AssistChatStore.kt`, `AssistChats.kt` (`turnSeq`, `countQuestion`), `AssistExecutor.kt` | `AssistFileFixesTest.lateAppFinishKeepsNewerLast`, `.pampaiLastAnswerIsRedacted` | ✅ |
| **L5** | `PampaiAssistFileModels.choose` prova i modelli come `ProviderFactory` (profondo, chat, e per OpenRouter i gratuiti del piano + `openrouter/free`, o la riserva senza l'interruttore), ognuno filtrato da «Solo modelli gratuiti». **Una decisione per domanda**: il servizio la passa all'esecutore (`AssistFileChoice` nel contesto); l'esecutore ricontrolla `formFor` sulla **sua** decisione prima del trasporto (anche per le domande dall'app), ne usa il tetto del testo e costruisce il servizio da `(provider, model)` | `PampaiAssistFileModels.kt`, `AssistFileChatService.kt`, `AssistExecutor.kt`, `AssistFileTurns.kt` | `PampaiAssistFileModelsTest.freeOnlyOpenRouterFindsFreeModel`, `.freeOnlySkipsPaidOpenRouter` (aggiornata: OpenRouter resta primo, col gratuito); `AssistFileFixesTest.serviceDecidesModelOnce` (1 decisione), `.executorRechecksItsOwnChoice` (`file_needs_text`, 0 richieste) | ✅ |
| **L6** | `fileChatPlan` dentro il `try`: anche un fallimento di preparazione salva il turno con il suo esito. Turno e contatore/`last` di PampAI **in una transazione**; un turno non salvato lancia `AssistFilePersistenceException` → `Outcome.PersistenceFailed` (distinto dal fornitore, nessun nuovo tentativo) | `AssistExecutor.kt`, `AssistChatStore.appendTurn`, `AssistFileChatService.kt`, `AssistFileChatViewModel.kt` | `AssistFileFixesTest.planFailureSavesFailedTurn`, `.turnWriteFailureIsNotSuccess` (trigger SQLite che rifiuta l'insert: `PersistenceFailed`, 1 sola richiesta, `questions` 0) | ✅ |
| **L7** | Un solo `popBackStack()` (guardia locale `left`, nessun `onDone` dopo l'eliminazione); `mutate` passa su IO prima del lucchetto; eliminazioni del repository su IO in uno scope durevole (`AssistDurable`, `NonCancellable`), anche «Svuota tutto» di «Dalle app»; `observeChats/Chat/Turns` aspettano l'avvio dei dati (PA-22); commento di `AssistGateActivity` corretto; entry point del worker pigro (`dagger.Lazy<AssistFileCleanup>`) | `AssistFileChatRoute.kt`, `AssistFileChatViewModel.kt`, `FromAppsViewModel.kt`, `AssistChatStore.kt`, `AssistChatRepository.kt`, `AssistDurable.kt`, `AssistFileCleanup.kt` | `AssistFileChatUiTest.deleteFromChatPopsOnlyOnce` (NavHost vero: si torna a «Dalle app»); `AssistFileFixesTest.deletesRunOffMainAndDurably` (nessuna cancellazione sul filo principale; «Svuota tutto» finisce a pagina chiusa), `.observeWaitsForDataStartup`; `DataStartupWiringTest.il worker delle copie non apre il database` | ✅ |
| **L8** | Correzione dei gettoni con la storia **di prima** della domanda e con quello che non e' il file (`intro` + domanda; sulle chat `Text` il blocco `<file-…>` non si sottrae da se'), saltata con strumenti offerti o usati; il valore vale per forma/modello/copia/caratteri (chiave in memoria, altrimenti stima e nuova correzione). Il termine della copia di una domanda di PampAI si rinnova solo dopo che il modello ha risposto (primo pezzo dello stream o risposta intera) | `AssistExecutor.kt`, `AssistFileChatService.kt` | `AssistFileFixesTest.textFileTokensExcludeTheFile`, `.originalFileTokensIgnoreNewTurn`, `.blockedAskDoesNotRenewCopy` (tetto al 100%: termine invariato, 1 chiamata HTTP) | ✅ |
| **L9** | Copia scaduta o sparita segnata subito (`markFileExpired`: `filePath = NULL`, `fileRemovedAtMillis`, copia tolta) dal servizio (la domanda continua senza file) e dall'esecutore; archivio: percorso canonico restituito, cartelle rifiutate, copia di riserva a meta' tolta, `CopyNotQueuedException` col solo tipo nel log; pulizia: prima i ritentativi poi `sweepFiles` (non due volte con un ospite appena nato), `pendingLeft` contato alla fine; il worker restituisce `retry()` finche' resta qualcosa | `AssistChatStore.kt`, `AssistFileChatService.kt`, `AssistExecutor.kt`, `PampaiAssistFileStorage.kt`, `AssistChatRepository.kt`, `AssistFileCleanup.kt`, `PampaiAssistHosting.kt` (`hostBuilt`) | `AssistFileFixesTest.missingCopyHealsNextQuestion`, `.expiredCopyIsMarkedOnAsk`, `.cleanupNeverLeavesStaleCopyRow`; `PampaiAssistFileStorageTest.deleteRejectsCopyFolders`; `AssistFileContinuationAndExpiryTest.workerRetriesWithPendingDeletes` (creato anche da `ResearchWorkerFactory` per riflessione) | ✅ |
| **L10** | Strumenti accesi in una chat fidata = `ToolsCallerOnly`: niente `cerca_web`/`leggi_pagina` finche' non c'e' la conferma per i dati che escono (.4d) | `AssistFileChatService.kt` | `AssistFileFixesTest.trustedToolsNeverReachTheWeb`; `AssistFileContinuationAndExpiryTest.pampaiQuestionsQueueToolsOff` | ✅ |
| **L11** | `fileActive`/`fileExpired` anche per l'ora (UI e «Dalle app»); bozza svuotata solo per una domanda partita (`sent`); `modelName` in `FluidAssistFileModelSwitch` («chiedi da `<app>`»); `refresh()` su `ON_RESUME`; `keepDays` dell'ospite; pillola solo per un PDF tagliato e «cambia» come avviso `FluidTone.Info` («Pagine scelte dall'app»); «Dalle app» conta voci + chat (chip, sottotitolo, righe, dialoghi, mai «0 voci»); «Togli la cronologia» e «Dimentica l'app» citano le chat dei file e le copie | `AssistFileChatModels.kt`, `AssistFileChatViewModel.kt`, `AssistFileChatRoute.kt`, `FromAppsRoute.kt`, `AssistAppsRoute.kt` | `AssistFileChatUiTest.expiredByClockShowsExpired`, `.blockedQuestionKeepsDraft`, `.wholePdfHidesPagesPill`, `.changePagesShowsInfoNotError`, `.switchNamesModelAndAskFromApp`, `.fileChatsOnlyAppHasNoZeroEntries` | ✅ |
| **L12** | Prove rosse reali, nomi sotto i 50 caratteri (il piu' lungo: `il worker delle copie non apre il database`, 42; fra i metodi in camelCase `directAssistExtrasWithoutTicketGoHome`, 37); tautologica sostituita | tutte le classi sopra | 37 prove nuove (25 core, 8 feature, 4 app) | ✅ |

### 11.4 Conteggi XML

Build `pampai-f4b-l-full-2` (`:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun
:app:testDebugUnitTest --rerun --continue --max-workers=2`), **PASS in 295 s**, dopo l'ultimo commit di codice `b053b2d`
(22:12:04 UTC); XML scritti fra le 22:13 e le 22:16, letti uno per uno.

| Modulo | XML | Test | Fallite | Errori | Saltate | Stale |
|---|---:|---:|---:|---:|---:|---:|
| `:core-assistant` | 111 | 816 | 0 | 0 | 0 | 0 |
| `:feature-assistant` | 34 | 176 | 0 | 0 | 0 | 0 |
| `:app` | 13 | 104 | 0 | 0 | 0 | 0 |
| **Totale** | **158** | **1096** | **0** | **0** | **0** | **0** |

Classi toccate: `AssistFileFixesTest` 19 (nuova), `AssistFileChatEndToEndTest` 6, `AssistFileContinuationAndExpiryTest` 10,
`PampaiAssistFileModelsTest` 5, `PampaiAssistFileStorageTest` 6, `PdfBoxAssistPdfPagesTest` 6, `AssistFileChatUiTest` 16,
`EntryHomeTest` 3, `MainEntryTest` 8, `AssistGateActivityTest` 17, `DataStartupWiringTest` 7.

### 11.5 Build degli APK e integrita'

- `:app:assembleDebug :app:assembleProva :app:processReleaseManifest --max-workers=2` (`pampai-f4b-l-assemble`): **PASS in
  510 s** (picco RAM 6,1 GB). Eseguiti `:app:minifyProvaWithR8` e `:app:lintVitalAnalyzeProva` + `:app:lintVitalProva`
  **senza errori ne' avvisi di R8**; prodotti `app-debug.apk` e `app-prova.apk`; il grafo di Hilt compila col ciclo
  `AssistChatStore` ↔ `PampaiAssistFileStorage` spezzato da `dagger.Lazy`. Nel manifest fuso di `release` il provider ha
  ancora `ASSIST_HOST = 4`. Gli avvisi del compilatore Kotlin sono quelli di prima (`hiltViewModel` deprecato).
- `git diff origin/main -- engine engine.properties`: **vuoto** (`engine/` a `31ca700a22961fd754039b8b94b7e4f98695a6f6`).
- `git diff origin/main --` `7.json` `8.json` `9.json` `10.json`: **vuoto**; `git diff d64553d -- 11.json`: **vuoto**.
- Nessuna chiave vera ne' prefissi di chiavi nel delta; il marcatore di redazione delle prove e' inventato
  (`token: FintoMarcatore…`). SEC-35: l'unico log nuovo (`AssistChatRepository`) scrive una frase fissa e il tipo
  dell'errore; PdfBox non scrive piu' i nomi delle chiavi del PDF (prova dedicata).

### 11.6 Limiti e note

- **L2, la finestra prima della riga in attesa.** La generazione di una chat nasce al suo primo `put` (la riga in attesa
  dell'ospite): una domanda ammessa ma la cui riga arriva **dopo** «Togli la cronologia»/«Svuota tutto» conta come una
  chat nuova (l'engine non da' a PampAI un aggancio all'ammissione, ed `engine/` resta fermo). Per «Dimentica l'app» non
  vale: la revoca toglie il si' e la chat nuova senza il si' non nasce (porta della ri-autorizzazione).
- **L3** resta anche come richiesta all'engine (`AiAssistFileGate` ignora l'esito della rinomina del `.cut`): PampAI ora
  non manda mai una copia non tagliata.
- **L8**: la chiave dei gettoni corretti vive in memoria; dopo un riavvio la prima domanda usa la stima e corregge di
  nuovo.
- Le prove Compose: nell'ambiente di prova la ripresa di un effetto dopo `withContext(IO)` non torna sul filo
  principale; nell'app (`AndroidUiDispatcher`) si'. Il riavvio del server T3 durante il lavoro ha fermato due lotti in
  coda (`red-2`, `red-4`), rifatti come `red-3`, `red-5`; nessuna build lasciata in coda.

---

## 12. Chiusura giri 2–3, doppio `SI UNISCE` e QA su dispositivo (`ba782dd`, `51bbe99`, `cdb6a06`)

### 12.1 Correzioni chirurgiche giri 2 e 3

- **Giro 2 (`ba782dd`, 12 file):** chiusi i residui della verifica giro 1 di Sol (`F4b-verifica1-sol.md`) e Neon (`F4b-verifica1-neon.md`):
  - **R1 (L2, varco pre-primo-`put`):** `PampaiAssistHosting.build` traccia `providerOwner` e `ready()` sul filo chiamante (`ThreadLocal<PendingAdmission>`); `AssistChatStore.put` legge e consuma la generazione sul filo chiamante **prima** di `write { runBlocking(io) }` e rifiuta `!record.ready && admitted < min` marcando `removed[chatId] = true` (`MAX_TRACKED = 16_384`, pruning `chatGenerations` su `advanceAllGeneration`).
  - **R2 (L3):** `AssistExecutor` rimuove subito la copia da Room e disco (`markFileExpired`) prima di lanciare `FileUnreadable` se il PDF parziale ha pagine errate.
  - **R3 (L4/L6):** `AssistChatStore.older` dà priorità ai turni persistiti in `assist_chat_turns` (`a == null && b != null -> true`, `a != null && b == null -> false`).
  - **R6 (L8):** `FileChatPlan.observeAnswer` verifica `carriesFile(request)` (binary parts / `fileTextBlock`) e cattura `sentNonFileChars` sui messaggi effettivamente inviati; `SpendFence` notifica una sola volta per stream/complete, così un riepilogo storia senza allegato non rinnova mai la copia e `correctFileTokens` resta esatto anche con storia compattata.
  - **R7 (L9):** check `!local.isFile` → `markFileExpired` spostato prima di `formFor` in `AssistExecutor`; logging SEC-35 per tipo eccezione in `AssistChatStore.discard`.
  - **R8 + Neon R2/R4 (L11):** `clock` + `refreshTick` + `ON_RESUME` in `FromAppsViewModel`/`FromAppsRoute`, `tick` + singola `models.choose` (`inspectModel`) in `AssistFileChatViewModel`, titolo dialogo «Togli app» differenziato.
  - **Neon R1/R3 (L5):** `PampaiAssistFileModels` allineato 1:1 a `ProviderFactory.hasFreeChat` (`AiFreeOnly.limit.chat != null`), saltando OpenRouter verso `GEMINI`/`GROQ` quando il catalogo non ha gratuiti; `AssistFileChatService.ask` controlla `choice == null` (`NotReady`) prima di `formFor`.
  - **Sol R9:** `trustedToolsNeverReachTheWeb` rafforzato con tool reali dell'app proprietaria (`archivio_leggi` ammesso, `archivio_salva`/`cerca_web`/`leggi_pagina` esclusi).
- **Giro 3 (`51bbe99`, 10 file):** chiusi gli ultimi micro-rilievi di Sol (`F4b-verifica2-sol.md`) e le 2 note informative di Neon (`F4b-verifica2-neon.md`):
  - **R2 al confine del registro (`AssistChatStore.put`):** verifica pagine via `dagger.Lazy<PdfBoxAssistPdfPages>` su nuovi PDF `Original` parziali (`!pages.whole`); in caso di mismatch (`P-27a`), chiama `discard(file.path)` e lancia `AiAssistException(FileUnreadable)` senza mai scrivere in Room (anche se il modello cambia prima dell'esecutore).
  - **R6 (`carriesFile` su `forceFinal`):** `request.messages.any { ... }` su `fileTextBlock` (copre `forceFinal` e retry `tool_use_failed`).
  - **R4:** clamp `minOf(chat.textChars, choice.capabilities.text.chars)` sulla lettura testo.
  - **R8 (`vmId`):** `vmId` per istanza `AssistFileChatViewModel` + `seenVm`/`seenSent` in `rememberSaveable` così la bozza si svuota su rotazione durante invio e resta integra su morte processo.
  - Richiesta **`P-27`** (`P-27a` `AiAssistFileGate` + `P-27b` `AiAssistHost.commit`) confermata nel backlog Engine **R36**.

### 12.2 Doppio `SI UNISCE` su `51bbe99` e suite finale

- **Critico 1 (GPT-6.2 Sol `xhigh`):** **`SI UNISCE`** (`docs/piano-4.0/revisioni/F4b-verifica3-sol.md`).
- **Critico 2 (Gemini 4 Neon `xhigh`):** **`SI UNISCE`** (`docs/piano-4.0/revisioni/F4b-verifica3-neon.md`, 0 bloccanti, 0 gravi, 0 medi, 0 bassi).
- **Suite unitaria finale** (`pampai-f4b-r3-final-and-apks`, `--rerun` per modulo, **PASS**): **1.109 / 1.109 test verdi** su **158 XML freschi** (`:core-assistant` 826 su 111 XML, `:feature-assistant` 179 su 34 XML, `:app` 104 su 13 XML; 0 falliti, 0 errori, 0 saltati, 0 stantii).
- **APK locali firmati `pampa.jks` v3 (`CN=Pampa, O=PampaStore, C=IT`):**
  - `app-debug.apk`: SHA-256 `B5DBB8379905918599626908412BBC2F1D99E1C500A66C3670A3664ED05CB996` (`apksigner` v3 OK)
  - `app-prova.apk` (R8 + `lintVitalProva` + `processReleaseManifest` `ASSIST_HOST = 4`): SHA-256 `3EA89E57EBC9EFCCAA9B6E3FD40B7416A234E8546CC7DB3E4C0568E98EFDA233` (`apksigner` v3 OK)

### 12.3 QA su dispositivo reale (`F4b-qa-dispositivo.md`)

Collaudo eseguito da Sol `xhigh` su **Samsung SM-X710 (`R52X50DKRBW`, Android 17.0)** esclusivamente su `dev.pampa.pampai.debug` (con disinstallazione finale e verifica che `dev.pampa.pampai` reale non sia mai stata toccata):
- **Parte A (`v10 → v11` in-place da baseline `f12-4a2` `60693AF7…`):** **PASS** — `pampai.db.v10-backup` valido (294.912 B, `user_version=10`), DB migrato `user_version=11`, `quick_check=ok`, presenti `assist_chats`, `assist_chat_turns`, `assist_pending_deletes` e indici, chiave finta Groq preservata (SHA-256 del DataStore cifrato identico prima/dopo).
- **Parte B (`debug` v11):** tutte le verifiche app **PASS** — `ASSIST_HOST=4`, processo unico, `AssistFileCleanupWorker` `ENQUEUED` + `Worker result SUCCESS`, Binder `SecurityException`, extra forgiati senza ticket → Home (L1), `OPEN_ASSIST_CHAT` da shell → Home, 0 crash/ANR/`SQLiteException`, **0 fughe SEC-35 da PampAI** (le uniche occorrenze nel logcat grezzo erano di `adbd` che registrava i comandi CLI del collaudo, eliminate via stdin nella Parte C).
- **Parte C (`prova` R8 minificata):** **PASS** — `debuggable=false`, `ASSIST_HOST=4`, processo unico, `AssistFileCleanupWorker` eseguito con `Worker result SUCCESS` dopo R8, difese Binder/L1/`OPEN_ASSIST_CHAT` OK, 0 crash/ANR/errori R8/occorrenze logcat.
- **Ispezione visiva (17/17 PNG letti):** 0 tagli di testo, 0 sovrapposizioni, 0 difetti bloccanti (unica nota minore solo debug: doppia riga omonima «Fluid Keyboard» nella lista app). Resta `NV` il ciclo file end-to-end con una build reale di Pampa Archive installata sullo stesso dispositivo.

