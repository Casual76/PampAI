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
