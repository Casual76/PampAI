# F12.pampai.4a2 — «Consenso, "Dalle app" e consumi per app» · report

- **Ramo:** `f12/4a2-consenso-dalle-app` (partito da `origin/main` `1a7ea23`, con `.1a`, `.1b`, `.3`, `.4a1` e **Fluid Engine R34 `31ca700`**)
- **Ambiente di esecuzione:** VM Cloud Linux (`computeinstance-e07ygww4cvs71pb2ht`, `gradle-slots` Linux)
- **Schema Room:** portato da **v9 a v10** (`usage_events.callerApp: String? = null` + `Index("callerApp")`, `@AutoMigration(9, 10)`, `10.json` esportato; `7.json`, `8.json`, `9.json` byte-identici)
- **Stato in breve:** tutte le parti **A–F** di [F4a2-brief.md](F4a2-brief.md) e il **giro 1 di correzioni (`K1–K11`)** di [F4a2-correzioni-brief.md](F4a2-correzioni-brief.md) implementati e provati; suite completa `pampai-f4a2-k1k11-full-1` **verde (1015/1015 test su 150 XML freschi, 0 fallite, 0 errori, 0 saltate, 0 stale)**; `:app:assembleDebug`, `:app:processReleaseManifest` e `:app:assembleProva` (con R8 completo e `lintVitalProva`) riusciti; `engine/` (`31ca700`) ed `engine.properties` intatti; schemi Room `7/8/9/10.json` invariati; ramo pushato su `origin/f12/4a2-consenso-dalle-app` (`main` non toccato).

---

## 1. Lista commit sul ramo `f12/4a2-consenso-dalle-app`

| Commit | Contenuto |
|---|---|
| `b1c4558` | **Prove rosse + scheletri API** (`Migration9To10Test`, `AssistRevocationTest`, `SpendCapTest`, `AssistBackgroundOriginTest`, `UsagePerAppTest`, `AssistUiTest`, estensioni `EntryHomeTest` e `MainEntryTest`). Rosso verificato via `gradle-slots` (`pampai-f4a2-red-3` + `pampai-f4a2-red-mig`). |
| `87f62b3` | **Core + Room v10 (`:core-assistant`):** `PAMPAI_DB_VERSION = 10`, `10.json` esportato, `UsageEvent.callerApp`, `AssistUsage`/`AssistExecutor` (`callerApp`, `AiAssistOrigin.Background`), `AssistHistoryStore.observeAll()` + guardia anti-riapparizione su `forget`, `AssistRevocationCoordinator` (4 operazioni), `SpendCapCoordinator` + `SpendCapStartupStep` + estensione `BudgetLedger`/`RuntimeBudgetCoordinator` per tetto giornaliero AI-06. |
| `bbb9b15` | **UI 4.0 + cablaggio (`:feature-assistant`, `:app`):** `AppMetaCache`/`SafePageAddress`, `AssistAppsViewModel`/`AssistAppsRoute` («App che usano PampAI»), `FromAppsViewModel`/`FromAppsRoute` («Dalle app» v1), sezione «Per app» + controlli/banner 80%/100% in `UsageViewModel`/`UsageRoute`, rotte `Routes.FromApps`/`Routes.AssistApps` in `PampaiRoot`, voce in `AriaDrawer` e `SettingsRoute`, `MainActivity.entryOf` per `EXTRA_ASSIST_CHAT`/`EXTRA_ASSIST_APP`. |
| *(commit report)* | Questo rapporto in `docs/piano-4.0/F4a2-report.md`. |

---

## 2. Verifica del rosso (prima dell'implementazione)

Sul commit `b1c4558`, eseguite via `gradle-slots` (`pampai-f4a2-red-3` e `pampai-f4a2-red-mig`, entrambi `FAIL` atteso):
- **`:core-assistant`:** `Migration9To10Test` 2/2 rosse (`10.json` assente, `PAMPAI_DB_VERSION == 9`), `AssistRevocationTest` 4/5 rosse (i 4 metodi di `AssistRevocationCoordinator` erano `NotImplementedError`; la guardia D9 `memoryProposalAllowanceNeverExposesPersonalMemory` già verde come invariante di `.4a1`), `SpendCapTest` 3/3 rosse, `AssistBackgroundOriginTest` 1/2 rossa (`backgroundAllowedRespectsCapAndMarksOrigin` rossa su `callerApp`/tetto; rifiuto senza consenso già verde).
- **`:feature-assistant`:** `UsagePerAppTest` 2/2 rosse, `AssistUiTest` 2/2 rosse, `EntryHomeTest.assistExtrasOpenFromAppsRoute` 1/3 rossa.
- **`:app`:** `MainEntryTest.assistExtrasReadAndRemoved` 1/4 rossa.

---

## 3. Copertura requisiti A–F

| Area | Requisito | Implementazione | Prove dedicate (tutte verdi) |
|---|---|---|---|
| **A** | Room v9 → v10, `callerApp` + `Index("callerApp")`, `10.json`, `7/8/9.json` invariati | `PampaiDatabase.kt` (`PAMPAI_DB_VERSION = 10`, `UsageEventEntity.callerApp: String? = null`, `Index("callerApp")`, `@AutoMigration(9, 10)`), `10.json`, `UsageRepository.kt` | `Migration9To10Test` (2), `MigrationsTest` (4) |
| **A** | `AssistUsage` / `AssistExecutor` popolano `callerApp` senza testo utente; `history = none` non scrive `usage_events` | `AssistUsage.sink(callerApp, record)`, `AssistExecutor.kt` passa `call.caller.packageName` | `SpendCapTest.assistWritesCallerAppToUsageEvents` |
| **B** | Pagina «App che usano PampAI» con componenti **Fluid Engine 4.0** (4 permessi, blocco, D9/PA-21, 3 azioni con `FluidAlert`, icone/nomi su IO con cache e fallback) | `AssistAppsViewModel.kt`, `AssistAppsRoute.kt`, `AppMetaCache.kt`, accesso da `SettingsRoute.kt` (HUB + ACTIONS) e dalla barra/header di `FromAppsRoute.kt` (`Routes.AssistApps`) | `AssistUiTest.assistAppsTogglesPassThroughHostAndMemory` |
| **C** | Pagina «Dalle app» v1 con componenti **4.0**: raggruppamento per app (PA-15), `observeAll()`, banner diagnostica errori scrittura senza testo utente, 200+ voci su 3+ app, testo semplice (Promessa 6), badge «In sottofondo» (P-16), «Apri in `<app>`» sicuro (P-14), eliminazione singola/app/tutto | `AssistHistoryStore.observeAll()`, `FromAppsViewModel.kt`, `FromAppsRoute.kt`, `SafePageAddress`, voce in `AriaDrawer.kt`, rotta `Routes.FromApps` in `PampaiRoot.kt` | `AssistUiTest.fromAppsGroups200EntriesAcross3Apps` |
| **C** | Deep-link `MainActivity.entryOf` per `EXTRA_ASSIST_CHAT` / `EXTRA_ASSIST_APP` → `Routes.FromApps` | `MainActivity.kt` (`entryOf` legge e rimuove gli extra), `PampaiRoot.kt` (`EntryRequest`, `EntryNavigationEffect`) | `MainEntryTest.assistExtrasReadAndRemoved`, `EntryHomeTest.assistExtrasOpenFromAppsRoute` |
| **D** | Tabella delle revoche (4 operazioni distinte + guardia race `host.forget` → `history.record` + D9/PA-21) | `AssistRevocationCoordinator.kt`, `AssistHistoryStore.beginForget`/`endForget`/`suppressedByForget` | `AssistRevocationTest` (5 prove: una per riga + D9) |
| **E** | Sezione «Per app» in `UsageViewModel`/`UsageRoute` + tetto giornaliero AI-06 (avviso 80% / blocco duro 100% prima della rete per chat e app esterne) | `PampaiSettingsStore.spendCapDailyRequests`, `SpendCapCoordinator.kt`, `SpendCapStartupStep` in `DataStartup.kt`, `BudgetLedger.kt` (`removeCap`, request cap senza falso `UNKNOWN_PRIOR_TOKENS`), `RuntimeBudgetCoordinator.kt` (`foregroundFallbackBounds` attivo solo con tetto + rollover mezzanotte), `UsageViewModel.kt`, `UsageRoute.kt` | `SpendCapTest.capWarnsAt80Percent`, `SpendCapTest.capBlocksAt100PercentBeforeNetwork`, `UsagePerAppTest.usageGroupsByCallerApp`, `UsagePerAppTest.usageUiShowsWarning80AndBlocked100` |
| **F** | Domande in sottofondo (`AiAssistOrigin.Background`, P-16): consenso `Allowed` obbligatorio, stesso `RuntimeBudgetCoordinator` e limiti, `origin = background` in `assist_history`, `callerApp` in `usage_events`, badge «In sottofondo» in UI | `AssistExecutor.kt` (`purpose = "assist-background"`), `PampaiAssistHosting`, `FromAppsRoute.kt` | `AssistBackgroundOriginTest.backgroundNeedsExistingConsent`, `AssistBackgroundOriginTest.backgroundAllowedRespectsCapAndMarksOrigin`, `AssistUiTest.fromAppsGroups200EntriesAcross3Apps` |

### Scelte tecniche degne di nota

- **Guardia anti-riapparizione su `forgetApp` (rilievo #5 di `.4a1`):** `AiAssistHost.finish()` può accodare `history.record(...)` subito dopo aver interrotto una sessione con `host.forget(pkg)`. `AssistRevocationCoordinator.forgetApp` racchiude `host.forget` tra `historyStore.beginForget(pkg)` e `historyStore.endForget(pkg, now) { isAllowed }` prima di `deleteApp(pkg)`: durante la finestra di `forget` e per gli eventi tardivi pre-cutoff (o finché il consenso non torna `Allowed`) `AssistHistoryStore.record()` scarta la voce della sessione appena uccisa senza impedire future sessioni se l'utente ri-autorizza l'app.
- **Compatibilità di `BudgetLedger` e `RuntimeBudgetCoordinator` con `SpendCapCoordinator`:** `RuntimeBudgetIntegrationTest` verifica che un coordinatore nudo senza fallback neghi con `UNBOUNDED_INPUT` e che qualsiasi cap con `money != null` senza tariffa fidata neghi con `UNTRUSTED_OR_UNBOUNDED_TARIFF`. `SpendCapCoordinator` usa quindi un tetto giornaliero a richieste (`tokens = Long.MAX_VALUE`, `money = null`), installa `foregroundFallbackBounds` solo mentre il tetto è configurato (`null` a riposo), si avvia tramite `SpendCapStartupStep` (`DataStartupModule`, rispettando `DataStartupWiringTest`) e gestisce il cambio giorno a mezzanotte via `beforeReserveHook`.
- **Igiene UI 4.0:** tutte le nuove schermate (`AssistAppsRoute`, `FromAppsRoute`) e gli aggiornamenti di `UsageRoute` usano solo componenti **Fluid Engine 4.0** (`FluidScreen`, `FluidSectionHeader`, `FluidListGroup`, `FluidListRow`, `FluidToggleRow`, `FluidCard`, `FluidChip`, `FluidButton`, `FluidAlert`, `FluidPromptAlert`, `FluidInlineMessage`); nessun `motif`, nessun `AlertDialog`/`Switch`/`Card` Material3 grezzo.

---

## 4. Tabella delle revoche (`AssistRevocationCoordinator`)

| Operazione | Metodo | Consensi Assist | Domande in corso | `assist_history` + hook chat/file | Ricordi dell'app / fonte | Chat normali PampAI | Prova dedicata |
|---|---|---|---|---|---|---|---|
| **Dimentica l'app** | `forgetApp(pkg)` | Revocati (`host.forget`) | Fermate subito, nessuna voce tardiva | Cancellati (`deleteApp` + `onForgetChats`) | Rimossi (`forgetFromApp`) + blocco memoria azzerato | **Intatte** | `AssistRevocationTest.forgetAppRevokesAllAndKeepsChats` |
| **Togli la cronologia** | `clearAppHistory(pkg)` | **Intatti** | **Intatte** | Cancellati (`deleteApp` + `onForgetChats`) | **Intatti** | **Intatte** | `AssistRevocationTest.clearHistoryKeepsConsentsAndMemories` |
| **Togli i ricordi di quest'app** | `forgetAppMemories(pkg)` | **Intatti** | **Intatte** | **Intatti** | Rimossi (`forgetFromApp`) | **Intatte** | `AssistRevocationTest.forgetMemoriesKeepsConsentsAndHistory` |
| **Revoca la fonte** | `revokeSourceGrant(id)` | **Intatti** | **Intatte** | **Intatti** | Grant disabilitato + ricordi del grant rimossi (`forgetFromGrant`) | **Intatte** | `AssistRevocationTest.revokeSourceKeepsAssistAndHistory` |
| **Invariante D9 / PA-21** | `setAppBlocked(pkg, false)` | — | — | — | Consente solo proposte, mai lettura | Prompt app **zero** ricordi personali | `AssistRevocationTest.memoryProposalAllowanceNeverExposesPersonalMemory` |

---

## 5. Suite di verifica finale e conteggi XML

### Comandi eseguiti via `gradle-slots` MCP (sul commit di codice `bbb9b15`, `2026-12-07 15:06:36Z`)

1. **Suite completa + Debug APK + Release Manifest (`pampai-f4a2-full-1`):**
   ```bash
   /usr/local/bin/node '/home/builder/gradle-mcp/src/runner.ts' --nome pampai-f4a2-full-1 --stima 6 --progetto '/home/builder/PampAI' -- --no-daemon --no-watch-fs :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:processReleaseManifest --max-workers=2
   ```
   Esito: `PASS, exit 0` in 460 s (`BUILD SUCCESSFUL in 7m 39s`, picco RAM 4311 MB).

2. **Build Prova con R8 (`pampai-f4a2-prova-r8`):**
   ```bash
   /usr/local/bin/node '/home/builder/gradle-mcp/src/runner.ts' --nome pampai-f4a2-prova-r8 --stima 5 --progetto '/home/builder/PampAI' -- --no-daemon --no-watch-fs :app:assembleProva --max-workers=2
   ```
   Esito: `PASS, exit 0` in 864 s (`BUILD SUCCESSFUL in 14m 23s`, inclusi `:app:compileProvaKotlin`, `:app:lintVitalProva`, `:app:minifyProvaWithR8`, `:app:optimizeProvaResources`, `:app:packageProva`; picco RAM 7573 MB).

### Conteggi XML reali per modulo (lettura diretta di tutti i `TEST-*.xml`)

Tutti i 147 file XML sono stati scritti tra `2026-12-07 15:09:49Z` e `2026-12-07 15:10:32Z`, dopo l'ultimo commit di codice `bbb9b15` (`15:06:36Z`): **0 stale**.

| Modulo | File XML | Test | Fallite | Errori | Saltate | Stale |
|---|---:|---:|---:|---:|---:|---:|
| `:core-assistant` | 103 | 740 | 0 | 0 | 0 | 0 |
| `:feature-assistant` | 31 | 149 | 0 | 0 | 0 | 0 |
| `:app` | 13 | 98 | 0 | 0 | 0 | 0 |
| **Totale** | **147** | **987** | **0** | **0** | **0** | **0** |

Incremento rispetto alla chiusura di `.4a1` (969 test su 141 XML): **+18 test** (+12 `:core-assistant`, +5 `:feature-assistant`, +1 `:app`) e **+6 nuove classi di test**. Tutti i nomi dei metodi di test aggiunti sono sotto i 50 caratteri (massimo: 49 caratteri).

Dettaglio delle classi nuove o aggiornate in `.4a2`:
- `Migration9To10Test`: 2/2 verdi
- `MigrationsTest`: 4/4 verdi
- `AssistRevocationTest`: 5/5 verdi
- `SpendCapTest`: 3/3 verdi
- `AssistBackgroundOriginTest`: 2/2 verdi
- `UsagePerAppTest`: 2/2 verdi
- `AssistUiTest`: 2/2 verdi
- `EntryHomeTest`: 3/3 verdi
- `MainEntryTest`: 4/4 verdi

---

## 6. Verifiche artefatti: schemi Room, APK/R8, `engine/`

### Schemi Room (`core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/`)

`git diff origin/main -- .../7.json .../8.json .../9.json` è **vuoto** (tutti e tre byte-identici).

| File | Byte | `identityHash` | Tabelle | SHA-256 |
|---|---:|---|---:|---|
| `7.json` | 56.008 | `bc8b4520aa70d6dde0bd58e521cbff87` | 24 | `59ce21f4f5068d7db4a338308147fc041bc8420247dddac6edbf85efc41ae6e2` |
| `8.json` | 56.470 | `9fb6bde5c02feab6d22dfd76e5856cd2` | 24 | `80a057a19b98eb1cfa99c1cd2c9d2eab2e2c1e55febea22f80dc482e71b8db55` |
| `9.json` | 60.069 | `860aaa31d23591ce0b67d8e393f250e8` | 25 | `937c48fc2097b8afac320ff4417a93bffc3ca21e0ce329035f185e4a3b710d4f` |
| `10.json` | 60.541 | `f7221b1225c2a7d1d180b8a91326d955` | 25 | `2c26faf402cdf407505f70294e09055b2022d88c8a9c7bb048dd80e583180969` |

In `10.json`, la tabella `usage_events` contiene `callerApp` (`affinity: TEXT`, nullable) e l'indice `index_usage_events_callerApp`.

### APK e R8 sulla VM

| Artefatto | Esito | Byte | SHA-256 | Nota firma |
|---|---|---:|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | **PASS** (`:app:assembleDebug`) | 123.006.027 | `a6e52822c4542845065e6bf14dc64dfe88c871809e3d1271a5c7db4d3818db18` | Firma debug (manca `pampa.jks` sulla VM) |
| `app/build/outputs/apk/prova/app-prova.apk` | **PASS** (`:app:assembleProva`, R8 + `lintVitalProva`) | 17.961.446 | `c01d1a390b6d09dc420016441b1ed11d9cb5ae066862352ac5b32bfe042dc277` | Firma debug (fallback automatico di `app/build.gradle` perché `pampa.jks` non è presente sulla VM: per il ponte Pampa reale occorre firmare in locale) |
| `:app:processReleaseManifest` | **PASS** | — | — | Manifest release valido |

### Integrità `engine/` e igiene

- `git diff -- engine engine.properties`: **vuoto**.
- `git -C engine rev-parse HEAD`: `31ca700a22961fd754039b8b94b7e4f98695a6f6`; `git -C engine status --porcelain`: **vuoto**.
- Nessun pattern di chiave/segreto (`gsk_`, `AIza`, `sk-or-`) nel diff del ramo; `local.properties` mai stampato né committato.

---

## 7. Cosa resta da verificare in locale / su dispositivo

- **Firma Pampa reale (`pampa.jks`):** la VM Linux non contiene il keystore `pampa.jks`; gli APK `debug` e `prova` sono stati verificati nella compilazione e in R8 con firma debug di fallback. Gli APK da installare per il ponte inter-app vanno rigenerati/firmati in locale sul PC con `pampa.jks`.
- **Verifica visiva e inter-processo su emulatore/dispositivo:** i flussi UI di «App che usano PampAI», «Dalle app», «Consumi» (sezione «Per app» + avviso 80% / blocco 100%) e deep-link `EXTRA_ASSIST_CHAT`/`EXTRA_ASSIST_APP` sono verificati con Robolectric + Compose UI Test; il lancio reale di «Apri in `<app>`» verso un'app Pampa installata e il rendering su schermo reale vanno verificati sull'emulatore/dispositivo.

---

## 8. Correzioni giro 1 · K1–K11

Chiusi tutti gli 11 punti di [F4a2-correzioni-brief.md](F4a2-correzioni-brief.md) (da [F4a2-critica-sol.md](revisioni/F4a2-critica-sol.md) e [F4a2-critica-opus.md](revisioni/F4a2-critica-opus.md)) sulla VM Cloud Linux (`computeinstance-e07ygww4cvs71pb2ht`), con prove rosse verificate e committate prima delle correzioni.

### Commit del giro 1 (`2ea39fc..HEAD`)

| Commit | Contenuto |
|---|---|
| `42f440b` | **Prove rosse K1–K11** (`SpendCapK1K3Test`, `UpdatesIsolationTest`, `AssistViewModelsTest`, estensioni `AssistRevocationTest`, `ProfileViewModelTest`, `UsagePerAppTest`, `AssistUiTest`, `MainEntryTest`). Rosso verificato via `gradle-slots` (`pampai-f4a2-k1k11-red-1` + `pampai-f4a2-k1k11-red-feat`: 27/27 nuove prove K1–K11 rosse nei 3 moduli). |
| `25b8bb9` | **Correzioni core (`:core-assistant`):** K1 (`USER_DAILY_CAP_ID` additivo in `BudgetLedger`, `DurableFoundation`, `ResearchScheduler`), K2 (rimozione `FOREGROUND_REQUEST_CAP_BOUNDS`/`foregroundFallbackBounds`, ammissione reale «solo richieste» in `BudgetLedger.reserve`), K3 (`SpendCapCoordinator` con `zoneProvider`, `syncLock` unico, ledger-before-DataStore, clock indietro/fuso, rollover live a mezzanotte `dayRolloverFlow` + `dayTicks`), K4 (`AssistHistoryStore` con guardia generazionale monotonica dentro il consumatore FIFO, zero clock civile, pulizia mappe e diagnostica senza testo), K6 (`AssistRevocationCoordinator` su scope applicativo `SupervisorJob` + `NonCancellable`, completamento di tutti i passi con `RevocationPartialException`), K8 (`revokeSourceGrant` delega una sola volta a `ResearchSources.revoke` sotto mutex), K9 (`AssistHistoryDao.observeAppCounts()` `COUNT(*) GROUP BY app`, schema v10 invariato). |
| `32b6253` | **Correzioni UI e integrazione (`:feature-assistant`, `:app`):** K1 (`ProfileViewModel` e `UpdatesRoute` filtrano `USER_DAILY_CAP_ID` e scelgono `existing` per id esplicito), K3/K5/K6/K11 (`UsageViewModel` con rollover mezzanotte, `actionError`, etichetta «PampAI»; `UsageRoute` con `parseDailyCapInput` `0` o `1..100_000` su `FluidPromptAlert`, banner errori `FluidInlineMessage`, nota sui tentativi), K6/K7/K9/K11 (`AssistAppsViewModel` con `OnSharedPreferenceChangeListener` rimosso in `onCleared`, `refresh()` su `ON_RESUME`, `observeVaultProblem()`, `observeAppCounts()`, `setBlocked(false) -> NotAsked`, `actionError`; `FromAppsViewModel` con `actionError`; `AssistAppsRoute` e `FromAppsRoute` con `FluidStatusBadge`, via duplicazioni azioni/nomi, `untrusted == true` senza «Apri in `<app>`»), K10 (`MainActivity.entryOf` interamente in `runCatching` + `replaceExtras(null)`, `EntryHolderViewModel` + `PampaiRoot.onEntryConsumed`), K11 (`SafePageAddress` validato sullo stesso `android.net.Uri` + `CATEGORY_BROWSABLE`). |
| *(commit report)* | Aggiornamento di `docs/piano-4.0/F4a2-report.md`. |

### Tabella esito K1–K11

| ID | Gravità | Stato | Prove dedicate (tutte verdi) |
|---|---|---|---|
| **K1** | Bloccante | **Chiuso** | `SpendCapK1K3Test.dailyCapDoesNotUnlockBackgroundResearch`, `dailyCapDoesNotBypassProfileWindow`, `dailyCapExhaustedSchedulesRetryAtMidnight`; `ProfileViewModelTest.profileExcludesDailyCapFromStateAndEditor`; `UpdatesIsolationTest.updatesSheetEditsProfileGlobalNotDailyCap` |
| **K2** | Grave | **Chiuso** | `SpendCapK1K3Test.dailyCapPlusTokenCapStillRequiresBounds`, `dailyCapOnlyAdmitsNullMaxOutputTokens`, `dailyCapNoUsageStaysUncappedUnknown` |
| **K3** | Bloccante | **Chiuso** | `SpendCapK1K3Test.concurrentCapChangeNeverResurrectsOldLimit`, `clockMovedBackwardRenewsWindow`, `roomErrorOnSetCapKeepsPreviousAndThrows`, `observeStatusResetsLiveAtMidnight`, `attemptStatesCountedCorrectlyByCap`; `UsagePerAppTest.usageVmExposesActionErrorOnCapFailure` |
| **K4** | Bloccante | **Chiuso** | `AssistRevocationTest.suspendedRecordBeforeEnqueueNeverReappears`, `clockBackAfterForgetAllowsReauthorizedEntry`, `lateRecordAfterEndForgetLoggedInDiagnostics` |
| **K5** | Grave | **Chiuso** | `UsagePerAppTest.customCapDialogRejectsInvalidKeepsActiveCap` |
| **K6** | Grave | **Chiuso** | `AssistRevocationTest.forgetAppCompletesEvenIfCallerCancelled`, `forgetAppContinuesAfterDaoFailureAndReports`; `AssistViewModelsTest.viewModelsExposeActionErrorWithoutCrash`; `UsagePerAppTest.usageVmExposesActionErrorOnCapFailure` |
| **K7** | Medio | **Chiuso** | `AssistViewModelsTest.unblockAppReturnsToNotAskedBlocksBackground` |
| **K8** | Medio | **Chiuso** | `AssistRevocationTest.revokeSourceCallsForgetOnceViaResearchSources` |
| **K9** | Medio | **Chiuso** | `AssistViewModelsTest.assistAppsReactsToExternalPrefsAndVaultError` |
| **K10** | Medio | **Chiuso** | `MainEntryTest.poisonedIntentExtrasNeverCrashAndClearExtras`, `pendingEntrySurvivesRotationUntilConsumed` |
| **K11** | Basso | **Chiuso** | `AssistUiTest.safePageAddressChecksUriIntentAndUntrusted`, `fromAppsGroups200EntriesAcross3Apps`; `UsagePerAppTest.pampaiChatLabelIsPlainPampai`, `usageGroupsByCallerApp` |

### Verifica finale giro 1 via `gradle-slots` (sul commit di codice `32b6253`, `2026-12-07 16:55:35Z`)

1. **Suite completa + Debug APK + Release Manifest (`pampai-f4a2-k1k11-full-1`):**
   - Comando: `:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:processReleaseManifest --max-workers=2`
   - Esito: `PASS, exit 0` in 317 s (`BUILD SUCCESSFUL in 5m 16s`, picco RAM 3621 MB).
   - `app-debug.apk`: 127.507.931 byte, SHA-256 `f1a2b12df567273cc4fc3117eb0e56af02b5f1e9d83a1b82088dafd56beb1608`.
2. **Build Prova con R8 (`pampai-f4a2-k1k11-prova-r8-2`):**
   - Comando: `:app:assembleProva --max-workers=2`
   - Esito: `PASS, exit 0` in 618 s (`BUILD SUCCESSFUL in 10m 17s`, inclusi `:app:compileProvaKotlin`, `:app:minifyProvaWithR8`, `:app:lintVitalAnalyzeProva`, `:app:lintVitalProva`, `:app:packageProva`; picco RAM 6600 MB).
   - `app-prova.apk`: 17.994.214 byte, SHA-256 `37d37bf498e6759473ee9f2edcb9cbd3d81dfb85f98991e679207592cd3d96a2`.

### Conteggi XML finali (lettura diretta di tutti i `TEST-*.xml`)

Tutti i 150 file XML sono stati scritti tra `2026-12-07 17:03:02Z` e `2026-12-07 17:03:47Z`, dopo l'ultimo commit di codice `32b6253` (`16:55:35Z`): **0 stale**.

| Modulo | File XML | Test | Fallite | Errori | Saltate | Stale | Delta vs prima del giro 1 |
|---|---:|---:|---:|---:|---:|---:|---:|
| `:core-assistant` | 104 | 757 | 0 | 0 | 0 | 0 | +17 test (+1 XML) |
| `:feature-assistant` | 33 | 158 | 0 | 0 | 0 | 0 | +9 test (+2 XML) |
| `:app` | 13 | 100 | 0 | 0 | 0 | 0 | +2 test |
| **Totale** | **150** | **1015** | **0** | **0** | **0** | **0** | **+28 test (+3 XML)** |

Integrità confermata al termine del giro 1:
- `git diff origin/main -- engine engine.properties`: **vuoto**; `engine/` pulito su `31ca700a22961fd754039b8b94b7e4f98695a6f6`.
- `git diff 2ea39fc -- core-assistant/schemas/`: **vuoto** (`7.json`, `8.json`, `9.json`, `10.json` byte-identici).
- Tutti i nuovi metodi di test hanno nome `< 50` caratteri (massimo: 45 caratteri).
- Nessun segreto nel diff (`gsk_`, `AIza`, `sk-or-`).

---

## 9. Rifiniture finali, doppio `SI UNISCE` e collaudo reale (emulatore + tablet SM-X710)

### Verifiche indipendenti e fix chirurgici finali (`5730567..bd6dac2`)
- **Critico 2 (Claude Opus 5.5 `high` primary):** **`SI UNISCE`** su `5730567` ([F4a2-verifica1-opus.md](revisioni/F4a2-verifica1-opus.md)), con due sole note basse da una riga (R1 `ResearchRunner.validatePlan`, R2 rilettura `host()` in `endForget`).
- **Critico 1 (GPT-6.2 Sol `xhigh`):**
  - Giro 1 ([F4a2-verifica1-sol.md](revisioni/F4a2-verifica1-sol.md)): 5 rilievi mirati su K3 (riserva a mezzanotte, rimozione/rollback/cancellazione, cambio fuso live), K4 (generazione catturata all'avvio sessione), K11 (sintassi URI RFC 3986) → chiusi dall'orchestratore in `8f5a313` insieme a R1/R2 (+7 prove mirate, **1.022 / 1.022 test verdi** su 150 XML locali freschi: `:core-assistant` 762, `:feature-assistant` 160, `:app` 100; 0 falliti/errori/saltati).
  - Giro 2 ([F4a2-verifica2-sol.md](revisioni/F4a2-verifica2-sol.md)): 5/7 chiusi, individuati gli ultimi 2 casi limite (K3 rimozione + doppio fallimento al riavvio; K4 sessione scaduta prima di `execute` dopo consumo di `awaitingReauth`) → chiusi dall'orchestratore in `d0eb1f5` (rimozione Room-prima + DataStore-dopo + `pendingFailClosedLimit`; filtro `unstartedFailure` esteso a `minAcceptedOf(app) > 0L` + prove di riavvio e post-gate).
  - Giro 3 ([F4a2-verifica3-sol.md](revisioni/F4a2-verifica3-sol.md)): **`SI UNISCE`** su `d0eb1f5`!

### APK finali firmati `pampa.jks` (`d0eb1f5`, `apksigner` 37.0.0 v3 `exit=0`)
- **Debug (Room v10):** `D:\pampai-build\f12-4a2\app\outputs\apk\debug\app-debug.apk` — SHA-256 `60693AF7FD77BBBED60837D5AD3CF12AE243889EAD37F6D6FA082D77AD990FFD` *(tenere come baseline v10 per `.4b`)*
- **Prova R8 (Room v10):** `D:\pampai-build\f12-4a2\app\outputs\apk\prova\app-prova.apk` — SHA-256 `AB36F867E4ADDAFDEC09E4373BC830A089EAE5E5ADB7857F73CC2BC21C079BA5`

### Collaudo su dispositivo reale + emulatore (Sol `xhigh`)
1. **Emulatore `Medium_Phone` (Android 17 preview, [F4a2-emulatore-sol.md](revisioni/F4a2-emulatore-sol.md)):**
   - **PASS** su migrazione in-place Room **`v9 → v10`** (dalla baseline `.4a1` `1A0ED698…`), backup `pampai.db.v9-backup` integro (`user_version = 9`, 290.816 B, `quick_check = ok`), colonna e indice `usage_events.callerApp`, chiave finta Groq preservata (identico SHA-256 DataStore cifrato), Home/Drawer/«Dalle app»/«App che usano PampAI»/Consumi (preset `20/giorno`), 0 crash/ANR/fughe su 53.374 righe di logcat. (L'host QEMU dell'emulatore API 37 si è spento al dialogo con tastiera «Altro…», confermato problema emulatore sul tablet vero.)
2. **Tablet reale Samsung SM-X710 (`R52X50DKRBW`, Android 17.0, solo `dev.pampa.pampai.debug`, [F4a2-tablet-sol.md](revisioni/F4a2-tablet-sol.md)):**
   - **PASS 21/21** su `debug` e `prova` R8: «Altro…» (`FluidPromptAlert`) si apre senza problemi su Android 17 reale in entrambe le build, input `abc` mostra errore, disabilita Salva e mantiene `20/giorno`; **K1** confermato in Profilo → Limiti degli aggiornamenti in entrambe le build; su R8 processo unico, 3 rifiuti Binder per firma diversa, `OPEN_ASSIST_CHAT` con ID inesistente torna alla Home; 16/16 PNG ispezionati (0 difetti bloccanti); 0 crash/ANR/errori di linkage/credenziali nei log; `dev.pampa.pampai.debug` disinstallata a fine collaudo, `dev.pampa.pampai` intatta.
