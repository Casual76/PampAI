# F12.pampai.3 — «La memoria che funziona» · report

Ramo `f12/3-memoria` nel worktree `D:\t3-worktrees\pampai\f12-3`, partito da `40bf833` (base `main` con F12.pampai.1a + F12.pampai.1b e brief F3). Engine fermo alla **R32 `610f78c5cb09c16f31b7b37354e10be2e1ff4a08`**. Schema Room portato da **7 a 8** (`PAMPAI_DB_VERSION = 8`) con `8.json` esportato e prova di migrazione `7 → 8` nello stesso commit. Niente push, nessuna modifica a `main`, `engine/` o altri worktree, nessuna lettura/stampa di `local.properties`.

---

## Commit

| Commit | Contenuto |
|---|---|
| `97c7e48` | **Prove rosse sulla base `40bf833`**: `MemoryF3RedTest` (8 test) e `MemoryUiF3RedTest` (2 test), verificate **10/10 rosse** (`pampai-f3-rosso2`) prima di toccare il codice di produzione. |
| `bf78039` | **Moduli engine e Room v7 → v8**: inclusi `engine-search` ed `engine-ai-memory` in `settings.gradle`, `engine.properties` e `core-assistant/build.gradle`; alzato `PAMPAI_DB_VERSION = 8` con `AutoMigration(7, 8)`, aggiunte `messages.memoryNoticesJson` e `memories.forgotten`, esportato `8.json`, aggiunta `Migration7To8Test` e aggiornata `MigrationsTest` nello stesso commit. Nessuna tabella legacy cancellata. |
| `a9f0a51` | **Cassaforte, passaggio `DataStartup` e `MemoryRepository`**: `MemoryVault` (apertura pigra una sola volta su IO, `AiMemoryInbox` sullo stesso `AiMemoryBook`, fallback sola lettura su Room se illeggibile), `MemoryModule`, `MemoryExtractorFactory` (`ModelTier.ROUTER` + `FreeOnlyGuard` + sink numerico verso `UsageRepository`, mai `AiDiagnosticsLog`/`Log.*`), `MemoryNoticeCodec`, `ProfileFieldLabels`, `MemoryMigrationStartupStep` (`DataStartupStep`, `order = 20`, `once = false`, tutte le difese e i due segni distinti), `MemoryRepository` adattatore su `AiMemoryBook` con sincronizzazione `memories.forgotten` / `aria_profile`, persistenza `memoryNoticesJson` in `ConversationsRepository`. |
| `b20197b` | **Dopo-turno, `AriaTools`, D4 = B e ricerca nella memoria**: `fromExternalApp` / `source` / `shareConfirmed` su `AssistantRequest`, `AriaTools` (`ricorda` con rifiuto `OutcomeRefused` e `confirmSafety`, `dimentica` sincronizzato su Room, `memoria_elenco`), `AssistantEngine` (`memory.prompt(question)`, snapshot di sessione **D4 = B** + `closeConversation`, dopo-turno asincrono su IO con le 7 guardie tassative e `AiMemoryTurn` limitato a `userText` + `previousAnswer`), integrazione `ResearchRunner` / `ResearchProfile` / `ResearchSources` con `AiMemoryBook` (seguendo `autoSave`, esclusioni, `forgetFromGrant` e sblocco passaggio profilo dopo chiarimento `unmapped`). |
| `6e5055d` | **UI `FluidMemoryPage`, pagina Promemoria separata e card in chat**: `MemoryRoute`/`MemoryViewModel` riscritti su `FluidMemoryPage` (in italiano, tutte le `FluidMemoryActions`, banner cassaforte in sola lettura, feedback R29/R32), nuova pagina separata `RemindersRoute` (`Routes.Reminders`), `FluidMemoryNoticeCard` sotto le risposte in chat con Annulla/Ricorda/No persistenti dopo riavvio e gestione `OutcomeNotFound`/`OutcomeRefused`, `ProfileRoute`/`ProfileViewModel` separati in «Cosa ricordo di te» e «Promemoria» con banner esclusioni `unmapped`, collegamenti aggiornati in `PampaiRoot`, `AriaDrawer` e `SettingsRoute`. |
| `35d2084` | **Suite completa di prove F3**: `MemoryMigrationTest`, `MemoryDefensesTest`, `MemoryAfterTurnAndD4Test`, `ResearchMemoryIntegrationTest`, `MemoryUiTest`. |
| `45529c6` | **Rifinitura costruttori, difesa letture esterne e prove verdi**: risolte ambiguità costruttori (`ResearchProfile`, `MemoryMigrationStartupStep`, `ProfileViewModel`), rafforzato `hasExternalReads` in `AssistantEngine` anche su `result.toolsUsed` / `result.log.tools`, allineate le fixture dei test fino a 100% verde su tutte le prove F3. |
| `21307f9` | **Compatibilità `memoria_elenco`**: riallineato `MemoriaElencoTool` a `MemoryRepository.list()` (filtrando i ricordi scaduti in `list()`), mantenendo intatte tutte le garanzie di `MemoryClassificationIntegrationTest`. |
| (questo) | Questo report (`docs/piano-4.0/F3-report.md`). |

---

## Le prove rosse sulla base `40bf833`

Prima di scrivere codice applicativo sono state introdotte 10 prove rosse (commit `97c7e48`), eseguite via `gradle-slots` (`pampai-f3-rosso2`, exit 1):
- **`:core-assistant` (`MemoryF3RedTest`, 8/8 fallite)**:
  1. `dbVersionIsEight` — `PAMPAI_DB_VERSION` era 7.
  2. `messageEntityHasMemoryNotices` — colonna `memoryNoticesJson` assente.
  3. `memoryEntityHasForgotten` — colonna `forgotten` assente.
  4. `schemaEightJsonExists` — `8.json` assente.
  5. `engineIncludesMemoryModules` — `engine.properties` privo di `engine-search` / `engine-ai-memory`.
  6. `assistantRequestHasExternalAppFlag` — `fromExternalApp` assente su `AssistantRequest`.
  7. `memoryMigrationStepExists` — classe `MemoryMigrationStartupStep` assente.
  8. `memoryModuleExists` — classe `MemoryModule` assente.
- **`:feature-assistant` (`MemoryUiF3RedTest`, 2/2 fallite)**:
  9. `routesHasReminders` — `Routes.Reminders` assente.
  10. `profileSplitsMemoryAndReminders` — `ProfileScreen` mostrava ancora la voce unica «Memorie e promemoria».

Dopo l'implementazione, tutte e 10 le prove sono verdi (e integrate dalla suite estesa di 24 ulteriori prove dedicate in 5 nuove classi + `Migration7To8Test`).

---

## Copertura dei requisiti (`F3-brief.md` § 1–9)

### 1. Moduli dell'engine (`engine-search` ed `engine-ai-memory`)
- Inclusi `engine-search` ed `engine-ai-memory` in `settings.gradle`, `engine.properties` (`engine.modules`) e `core-assistant/build.gradle`.
- `engine/tools/engine-doctor.ps1 -AppRoot .` verifica **«Tutto a posto»** su tutti i 12 moduli dell'engine, commit `610f78c`, zero modifiche locali in `engine/`.
- Build `debug`, `prova` (con R8 `minifyProvaWithR8` + `lintVitalProva`) e `processReleaseManifest` tutte verdi senza regole ProGuard aggiuntive necessarie.

### 2. Schema Room v7 → v8 (senza cancellare tabelle esistenti)
- `PAMPAI_DB_VERSION = 8` in `core-assistant/.../db/PampaiDatabase.kt` con `AutoMigration(from = 7, to = 8)`.
- Aggiunte `messages.memoryNoticesJson: String? = null` (`@ColumnInfo(defaultValue = "NULL")`) e `memories.forgotten: Boolean = false` (`@ColumnInfo(defaultValue = "0")`).
- Tutte le tabelle esistenti (`memories`, `aria_profile`, `aria_dependencies`, `aria_evidence`, `aria_grants`, `aria_exclusions`) restano sul disco come paracadute.
- Esportato e committato `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/8.json` nello stesso commit (`bf78039`) insieme a `Migration7To8Test` (`MigrationTestHelper` da `7.json` a `8`) e `MigrationsTest` aggiornato.

### 3. `MemoryModule`, apertura sicura di `AiMemoryBook` ed estrattore
- `core-assistant/.../di/MemoryModule.kt` espone `AiMemoryInbox` (via `MemoryVault.inboxHandle()` collegato allo stesso `AiMemoryBook`).
- `core-assistant/.../memory/MemoryVault.kt` apre `AiMemoryBook.open(context, AiMemoryConfig(autoSave = false))` una sola volta su `Dispatchers.IO` (mai sul filo principale), espone `StateFlow<MemoryVaultState>` e `StateFlow<MemoryVaultProblem?>`.
- **Cassaforte illeggibile**: se `AiMemoryBook.open` lancia eccezione, `MemoryVault` non tocca né azzera il file, entra in `MemoryVaultState.Unreadable(problem)`, `MemoryRepository` ripiega in **sola lettura** sulle righe di Room (`memories WHERE forgotten = 0`, filtrando `looksSecret` nel prompt) e rifiuta ogni scrittura distruttiva; la pagina «Cosa ricordo di te» mostra il banner dedicato con azione «Riprova ad aprire».
- `core-assistant/.../memory/MemoryExtractorFactory.kt` crea `AiMemoryExtractor` sul modello del router (`guarded.model(ModelTier.ROUTER)`), avvolto da `FreeOnlyGuard`, con `openRouterFallbacks = emptyList()`, contabilizzato da `RuntimeBudgetCoordinator.foreground(..., "memory-extract")` e collegato a `UsageRepository` tramite `sanitizedUsageSink` (solo numeri di gettoni/durata, azzerando `providerMessage`/`failedGeneration`, mai testo). **Zero** riferimenti eseguibili ad `AiDiagnosticsLog` o `android.util.Log` in tutto il sottosistema memoria.

### 4. Passaggio di ricordi e profilo dentro `DataStartup` (PA-22)
- `core-assistant/.../startup/MemoryMigrationStartupStep.kt` registrato via `@Binds @IntoSet` in `DataStartupModule` (`order = 20`, dopo database `0` e `FreeOnlyStartupStep` `10`; `once = false`, costruzione leggera con `Provider`, esecuzione su `Dispatchers.IO`).
- **Difese verificate**:
  1. `DatabaseRecovery.notice.value != null` (`CORRUPTION_SEEN`, `BACKUP_FAILED`, ecc.) → blocca il passaggio, non scrive alcun segno.
  2. `memories` vuota con `RecoveryKind.RESET` / `KEPT_IN_PLACE` o file `broken-*` / `*.broken-*` nella cartella dei database → blocca il passaggio, non scrive alcun segno.
  3. Cassaforte illeggibile (`MemoryVaultState.Unreadable`) → non segna nulla, non fa fallire `DataStartup` (l'utente mantiene accesso alle chat), lascia la memoria in sola lettura su Room.
  4. Due segni distinti e persistenti per archivio (`$archive|memoriaPassata = 7`, `$archive|profiloPassato = 7`), scritti solo dopo verifica esatta dei conti:
     - `memories`: `res.imported + res.alreadyImported + res.duplicates + res.empty == rows.size` (verificato anche con riga `looksSecret`, contata in `secretLike` e inclusa in `imported`).
     - `aria_profile`: bloccato se esiste anche una sola esclusione `unmapped` (senza bloccare `memories`!); chiarita l'esclusione, al giro successivo importa con `res.imported + res.alreadyImported + res.duplicates + res.empty + res.inactive + res.excluded == rows.size` e segna `profiloPassato = 7`. Seconda apertura: zero doppioni.

### 5. `MemoryRepository`, `AriaTools`, prompt e D4 = B
- `core-assistant/.../db/MemoryRepository.kt` è adattatore sottile sopra `AiMemoryBook` (e fallback sola lettura su `MemoryDao` se illeggibile), con tutte le API del book (`observeMemories`, `observePending`, `observeNotices`, `observeExclusions`, `observeBlockedApps`, `observeAutoSave`, `vaultProblem`, `prompt(question)`, `remember`, `correct`, `setPinned`, `forget`, `forgetAndExclude`, `forgetAll`, `forgetFromApp`, `forgetFromGrant`, `setAppBlocked`, `setAutoSave`, `includeExclusion`, `answer`, `undo`, `afterTurn`).
- **Dimentica sincronizzato con Room**: `forget`, `forgetAndExclude`, `forgetAll`, `forgetFromApp`, `forgetFromGrant`, `exclude`, `undo` aggiornano anche `memories.forgotten = 1` in Room per gli ID `legacy-<id>` (o tutte le righe in `forgetAll`) e `aria_profile.status = 'FORGOTTEN'` per `profile-<id>` / app / grant / tutto, impedendo qualsiasi resurrezione in caso di nuovo passaggio su cassaforte vuota.
- `core-assistant/.../tools/aria/AriaTools.kt`:
  - `ricorda`: rispetta chat temporanee, telefono bloccato, `fromExternalApp`, `TurnPrivacy`, `confirmSafety` su letture esterne (incluse app collegate ed `EXTERNAL_READERS`), gestisce esplicitamente `OutcomeRefused` (messaggio chiaro senza salvare segreti) e aggancia gli avvisi al turno.
  - `dimentica`: conferma obbligatoria, cancella tramite `MemoryRepository` (sincronizzato su Room).
  - `memoria_elenco`: elenca tramite `MemoryRepository.list()` (senza scaduti) rispettando `locked`, `fromExternalApp` e `TurnPrivacy.storedKnowledgeAllowed == false`.
- **Prompt e D4 = B (`AssistantEngine.kt`)**:
  - Blocco ricordi costruito con `memory.prompt(question)` (vuoto con `locked`, `fromExternalApp` o `!storedKnowledgeAllowed`).
  - **D4 = B**: `CachedConversation` conserva lo snapshot dei ricordi della sessione aperta (`sessionShownMemories` + `sessionBookSnapshot`). Cancellare un ricordo lo rimuove subito da `AiMemoryBook` e da nuove conversazioni, mentre resta visibile nella conversazione già aperta in memoria finché non viene chiusa (`closeConversation`) o riaperta; nuovi ricordi aggiunti entrano comunque nel blocco.

### 6. Dopo-turno (`afterTurn`) e card persistenti in chat
- In `AssistantEngine.kt`, dopo `Done`, l'estrazione parte asincrona su `Dispatchers.IO` (`runtime.scope`), protetta da `FreeOnlyGuard` e `RuntimeBudgetCoordinator`, senza mai bloccare `Done` né fallire la risposta.
- **Tutte e 7 le guardie tassative applicate**: chat temporanea (`stored.temporary || request.temporary`), telefono bloccato (`locked`), turno privato (`turnPrivacy.privateTurn`), «Condividi» senza conferma (`source == "share" && !shareConfirmed`), domanda senza memoria (`!storedKnowledgeAllowed || onlyProvidedContent`), domanda da altra app (`request.fromExternalApp`, PA-21 / D9 = A, spegne anche il prompt), letture esterne nel turno (`toolContext.traces` con `app != null` o `EXTERNAL_READERS`, più difesa su `result.toolsUsed` / `result.log.tools`).
- `AiMemoryTurn` riceve **solo** `userText` e `previousAnswer` (catturata prima di `orchestrator.ask`), mai output di tool, pagine, schermo, notifiche o allegati.
- Gli `AiMemoryNotice` prodotti vengono serializzati in `messages.memoryNoticesJson` tramite `MemoryNoticeCodec` (`kotlinx.serialization`).
- `ChatMessages.kt`, `ChatViewModel.kt`, `ChatRoute.kt`: renderizzano `FluidMemoryNoticeCard` (`FluidMemoryStrings.of(fluidLanguage())`) sotto ogni risposta con `memoryNotices`, sincronizzano gli avvisi vivi dal book, persistono in Room ogni esito di Annulla / Ricorda / No (funzionante anche dopo riavvio), mostrano feedback chiaro e chiudono i bottoni su `OutcomeNotFound` («Questa proposta è scaduta.») e `OutcomeRefused` («Non salvo ciò che sembra una chiave o una password.»); il tocco sulla card apre `Routes.Memory`.

### 7. La ricerca scrive nella memoria (seguendo «Ricorda da solo»)
- `ResearchRunner.publishResearchToMemory` propone i fatti accettati dalla sintesi in `AiMemoryBook` con `AiMemorySource.research(app, appLabel)`, prove `AiMemoryEvidence`, `limitations`, `derivedBy`, `origin`.
- Con `autoSave = false` (di serie) i fatti entrano in `pending` («Da confermare»); con `autoSave = true` entrano subito con avviso e Annulla.
- Rispetta esclusioni (`book.exclusions`), consensi (`profilingConsent`, `ResearchAcceptance`), `ResearchProfile` (`correct`/`forget`/`exclude`/`reenable`, con riavvio automatico della migrazione profilo dopo chiarimento `unmapped`) e revoche (`ResearchSources.revoke` e `AUTHORIZATION_CHANGED` chiamano `memory.forgetFromGrant`).

### 8. UI: «Cosa ricordo di te» (`FluidMemoryPage`) e pagina Promemoria separata
- `feature-assistant/.../memory/MemoryRoute.kt` e `MemoryViewModel.kt`: montano `FluidMemoryPage` di `engine-ai-ui` con `FluidMemoryStrings.of(fluidLanguage())` e tutte le 11 callback di `FluidMemoryActions` (`add`, `correct`, `setPinned`, `forget`, `forgetAll`, `forgetFromApp`, `setAppBlocked`, `answer`, `setAutoSave`, `forgetAndExclude`, `include`), banner cassaforte in sola lettura con «Riprova ad aprire» e notifiche chiare per `OutcomeNotFound` / `OutcomeRefused` / sola lettura.
- `feature-assistant/.../memory/RemindersRoute.kt`: nuova pagina dedicata per i promemoria sulla rotta `Routes.Reminders`, collegata in `PampaiRoot.kt`, `ProfileRoute.kt`, `AriaDrawer.kt`, `SettingsRoute.kt` e chip `AriaChips.REMINDER`.
- `ProfileRoute.kt`: separa «Cosa ricordo di te» (`Routes.Memory`) e «Promemoria» (`Routes.Reminders`), e mostra il banner «Passaggio del profilo in attesa» con azione «Chiarisci esclusioni» quando esistono esclusioni `unmapped`.

### 9. Revoche lato memoria e invarianti di sicurezza
- Coperte e testate esplicitamente: «Dimentica l'app» (`forgetFromApp` + `setAppBlocked`), «Togli i ricordi di quest'app» (`forgetFromApp`), «Revoca la fonte» (`ResearchSources.revoke` → `forgetFromGrant`), «Dimentica e non imparare più» (`forgetAndExclude`) e ripristino (`includeExclusion`).
- Verificato `AskInput(..., strictToolExecution = true)` intatto in `AssistantEngine.kt:497` e `FreeOnlyGuard` attivo sull'estrattore (`MemoryAfterTurnAndD4Test.freeOnlyBlocksPaidOpenRouterExtractor`).

---

## Prove d'uscita e risultati finali

### Run completo obbligatorio (`gradle-slots`, `pampai-f3-full3`)
Comando eseguito da `D:\t3-worktrees\pampai\f12-3`:
```
:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest --continue --max-workers=2
```
Esito: **`BUILD SUCCESSFUL in 2m 48s` (`[gradle-slots] FINE pampai-f3-full3: PASS, exit 0 in 169 s`, picco RAM 2777 MB)**.

### Totali XML (0 falliti, 0 errori, 0 saltati)

| Modulo | Suite XML | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 83 | 537 | 0 | 0 | 0 |
| `:feature-assistant` | 25 | 123 | 0 | 0 | 0 |
| `:app` | 9 | 70 | 0 | 0 | 0 |
| **Totale** | **117** | **730** | **0** | **0** | **0** |

Dettaglio delle suite nuove / aggiornate per F3 (tutte con 0 falliti, 0 errori, 0 saltati):
- `Migration7To8Test`: 1 (prova 1: migrazione reale `7.json → 8` con chat ad albero, allegati, `memories` inclusa riga `looksSecret`, `aria_profile` + `aria_evidence` + `aria_grants` + `aria_exclusions`)
- `MigrationsTest`: 4 (aggiornato alla v8)
- `MemoryF3RedTest`: 8 (8/8 rosse sulla base → 8/8 verdi)
- `MemoryMigrationTest`: 3 (prova 2: `importLegacy` + `importProfile` in `DataStartup`, conto esatto con `looksSecret`, seconda apertura senza doppioni, blocco `unmapped` sul solo profilo e sblocco dopo chiarimento)
- `MemoryDefensesTest`: 5 (prove 3–4: stop con avviso in `DatabaseRecovery`, stop con `memories` vuota + file `broken-*`, fallback sola lettura con cassaforte illeggibile senza scritture né memoria vuota, `memories.forgotten` persistente contro perdita cassaforte su singolo ricordo e `forgetAll`)
- `MemoryAfterTurnAndD4Test`: 6 (prove 5–6: dopo-turno + persistenza card + Annulla dopo riavvio + `UsageRepository` senza testo + esclusione da `AiDiagnosticsLog`, blocco su tutte e 7 le guardie inclusa `fromExternalApp`, `FreeOnlyGuard` su OpenRouter a pagamento, **D4 = B** in chat aperta vs nuova chat / `closeConversation`, `OutcomeNotFound`, `ricorda` che rifiuta segreti)
- `ResearchMemoryIntegrationTest`: 3 (prove 7–8: ricerca che segue `autoSave = false` / `autoSave = true`, rispetto esclusioni, revoche `forgetFromGrant` via `ResearchSources.revoke`, `forgetFromApp`, `setAppBlocked`, `forgetAndExclude`, `includeExclusion`)
- `MemoryUiF3RedTest`: 2 (2/2 rosse sulla base → 2/2 verdi)
- `MemoryUiTest`: 7 (prove 5, 8, 9: `FluidMemoryPage` in italiano, banner sola lettura con retry, card chat con domanda e feedback scaduto, `RemindersRoute` separata e raggiungibile da Profilo, banner `unmapped` su Profilo, `OutcomeNotFound`/`OutcomeRefused` in `MemoryViewModel` e `ChatViewModel`)
- `ProfileNavigationTest`: 1; `DataStartupWiringTest`: 6.

### Verifica firme APK (`apksigner verify --verbose`)

| Variante | File | Dimensione | Schema | Firmatari | Exit |
|---|---|---:|---|---:|---:|
| `debug` | `D:\pampai-build\f12-3\app\outputs\apk\debug\app-debug.apk` | 121.608.048 B | v3 (`Verifies`) | 1 | 0 |
| `prova` (R8) | `D:\pampai-build\f12-3\app\outputs\apk\prova\app-prova.apk` | 17.541.660 B | v3 (`Verifies`) | 1 | 0 |

### Problemi intermedi incontrati e risolti
1. **Ambiente SDK**: `ANDROID_HOME` non era esportata nella shell di default; risolto passando `$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"` senza mai leggere/toccare `local.properties`.
2. **Ordine esportazione `8.json`**: al primo giro KSP `mergeDebugUnitTestAssets` era partito prima dell'export di `8.json`; committato `8.json` nel repo, risolto dal giro successivo.
3. **Directory di lavoro del runner**: un giro intermedio (`pampai-f3-mirati2`) aveva eseguito `gradlew.bat` dalla directory root invece che dal worktree `D:\t3-worktrees\pampai\f12-3`; rilevato immediatamente dai percorsi di output, verificato `git status` del checkout principale (pulito) e rilanciate tutte le build con `Set-Location 'D:\t3-worktrees\pampai\f12-3'`.
4. **Compilazione / test**: risolti sovraccarichi costruttori (`ResearchProfile`, `ProfileViewModel`), `runCatching` su `this` nel costruttore secondario di `MemoryMigrationStartupStep`, distinzione `AiMemoryExtractor.Schema` vs `AiRouter` nei mock di `MemoryAfterTurnAndD4Test`, `AreaConfiguration(enabled = true)` per `COMMIT_FENCED` in `ResearchMemoryIntegrationTest`, difesa `hasExternalReads` estesa anche a `result.toolsUsed`/`result.log.tools`, allineamento di `MemoriaElencoTool` a `MemoryRepository.list()` per `MemoryClassificationIntegrationTest` (729/730 → 730/730).
5. **Flake transitorio Windows DataStore**: in `pampai-f3-full2` un test preesistente non toccato (`ModelStyleWiringTest`) ha subito `java.nio.file.AccessDeniedException` su `atomicMove` di `ai.preferences_pb.tmp`; rilanciato il giro completo `pampai-f3-full3`, passato pulito **730/730** con exit 0.

---

## Difetti rilevati nell'engine

Nessun difetto rilevato in `engine/` (R32 `610f78c5cb09c16f31b7b37354e10be2e1ff4a08`).

---

## Cosa resta da verificare sull'emulatore / dispositivo

1. **Migrazione reale su dati esistenti**: aggiornamento da un APK precedente (Room v7 con ricordi e profilo reali) a `app-prova.apk` (Room v8), verificando l'arrivo in «Cosa ricordo di te» senza duplicati al secondo avvio e l'assenza di cali di fluidità allo startup (apertura cassaforte e migrazione su IO).
2. **Flusso interattivo dopo-turno e riavvio processo**: invio di un messaggio con fatto personale in chat (con `autoSave` spento e poi acceso), verifica visiva della `FluidMemoryNoticeCard` sotto la risposta, kill dell'app, riapertura della conversazione e tocco su **Ricorda** / **No** / **Annulla**.
3. **Condivisione da altra app e schermata di blocco**: verifica sul dispositivo reale che una condivisione («Condividi con Aria») non confermata e una domanda da `PampaiSession` a telefono bloccato non attivino il dopo-turno e non espongano ricordi personali.
4. **Resa visiva**: ispezione su schermo reale (tema chiaro/scuro e vetro liquido) di `FluidMemoryPage`, del banner cassaforte in sola lettura, della nuova pagina `RemindersRoute` e del nuovo cassetto / profilo.
