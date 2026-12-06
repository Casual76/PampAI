# F12.pampai.1b — Primo giro di correzioni (C1–C9) · report

Ramo `f12/1b-engine-4` nel worktree `D:\t3-worktrees\pampai\f12-1b`, a partire dal commit `1f03060`.
Engine fermo alla **R32 `610f78c5cb09c16f31b7b37354e10be2e1ff4a08`**, schema Room fermo alla **v7** (`7.json` intatto), `main` e `engine/` non toccati, nessun push, nessun dispositivo o emulatore.

## Commit del giro

| Commit | Contenuto |
|---|---|
| `f23e6ab` | Le due critiche indipendenti su `1f03060` (`docs/piano-4.0/revisioni/F1b-critica-sol.md`, `F1b-critica-neon.md`) e il brief del giro (`docs/piano-4.0/F1b-correzioni.md`). |
| `6a45fde` | **Prove rosse C1–C9** sul comportamento di `1f03060` (difese spente, soli agganci di firma/estrazione a comportamento invariato): 32 nuovi test aggiunti, di cui **29 rossi sui difetti reali** e **3 controlli verdi** (caso inverso C3, override `applicationLocales` non italiano e percorso API 31 di C9). |
| `b80214a` | **Correzioni C1–C9** su `:core-assistant`, `:feature-assistant` e `:app`, più adeguamento di due fixture preesistenti (`ModelStyleWiringTest`, `CopioneTest`) rese coerenti con le nuove garanzie. |
| (questo) | Questo report (`docs/piano-4.0/F1b-correzioni-report.md`). |

## Tabella C1–C9

| ID | Gravità | Origine | Area | Correzione applicata | Prove |
|---|---|---|---|---|---|
| **C1** | Grave | Sol G1 | PA-24 | `musica_salva` esclusa dal catalogo offerto in `RegistryHolder` (`musicTools(variant)`), bloccata in `MusicaSalvaTool.describe`/`run` con `ProvaWrites.toolRefusal()` (`TEST_BUILD_WRITE_OFF`, «spento nella PampAI di prova») e bloccata al trasporto in `FluidifyClient.custom(CMD_LIKE)` nelle build di prova (`variant.testBuild`); `variant` passato nel `PampaiToolContext` da `AssistantEngine`. Audit completo di tutti i 72 strumenti locali (vedi sotto). | `ProvaLocalWritesTest` (3/3: 3 rosse → 3 verdi) |
| **C2** | Grave | Sol G2 + Neon N-01 | PA-06 | `FreeOnlyGuard.Guarded.transcribe` blocca STT OpenRouter a pagamento (`FreeOnly.blocksStt`/`isFreeStt`); `DualSttEngine` inietta `FreeOnlyGuard` e applica `.map(freeOnly::wrap)` a `providers.ordered(STT)`; `ScriptedProvider.transcribe` risponde dal copione (`TRANSCRIPT` su `testo`/`strumento`, HTTP 503 su `errore`) senza rete. | `FreeOnlyTest` (+2) e `CopioneTest` (+1) (3 rosse → 3 verdi) |
| **C3** | Grave | Sol G3 + Neon N-03 | PA-06 | `FreeOnly.blocksAttempt` controlla primario + tutti gli `modelCandidates` + `webSearch`. `RuntimeBudgetCoordinator.Adapter.beforeAttempt` verifica `FreeOnlyGuard.blocksAttempt` prima e **dopo** `ledger.reserve` (e dopo `dispatches().insert`), rilasciando subito la riserva con `NOT_DISPATCHED` (`withContext(NonCancellable)`) prima di lanciare `ProviderAdmissionDenied("FREE_ONLY")`. `FreeOnlyGuard.Guarded` aggancia un `ProviderAttemptLifecycle` (`withAttemptGuard`) che blocca `openRouterFallbacks` a pagamento e retry 400 al confine di `ProviderWireAttempt.begin`, traducendo `AttemptBlocked` in `AiError.RateLimited(freeModelCap = true)`. Nota Sol M5 (`MODEL_NOT_ALLOWED` sulle riserve multiple) lasciata invariata per `.2a`. | `FreeOnlyTest` (+3: 2 rosse + 1 controllo caso inverso → 3 verdi) |
| **C4** | Medio | Sol M4 + Neon N-02 + N-09b | PA-06 | `PampaiApplication` avvia `modelsMaintenance.runDaily()` solo dopo `dataStartup.ensureStarted()` e `dataStartup.state.first { it.usable }`; `ModelsMaintenance.runDaily` attende comunque `awaitStartup()` prima di `refreshIfStale`. `FreeOnlyStartupStep` legge anche `aria_research_plans` (`savedResearchPlanModels` sullo stesso DataStore di `ResearchSetup`), i job attivi `READY`/`RUNNING` di `aria_jobs` (`DurableDao.activeJobs`, nessuna modifica schema Room), e `settings.sttModels[OPENROUTER]` esplicito (mai il default `AiDefaults.OPENROUTER_STT`); `FreeOnly.surelyPaid` ispeziona anche `catalogue.stt`; `SharedPreferences` aperto in modo pigro dentro `run()`. | `FreeOnlyStartupStepTest` (+5: 5 rosse → 5 verdi) |
| **C5** | Medio | Sol M1 + Neon N-07 + N-09a | PA-24 | `ProvaWrites.writes`/`blocks`/`offered`/`guard` valutano **sia** il catalogo grezzo (`raw`, pre-`SourceBridgePolicy`) **sia** quello normalizzato (`gated`): l'unione di `action`, `needsConfirmation`, `longRunning`, `SourceBridgePolicy.actionFor` e dell'intera catena `group.parent` (con `HashSet` anti-ciclo) determina la scrittura; nomi assenti da uno dei due cataloghi o gruppi sconosciuti/vuoti/ciclici contano come scrittura. `RemoteCatalogs.prepareHost` imposta `ConnectedApp.toolCount = mounted?.tools?.size ?: 0`. | `ProvaWritesTest` (+4: 4 rosse → 4 verdi) |
| **C6** | Medio | Neon N-04 | PA-04 | `EntryRequestEffect` (`PampaiRoot.kt`) verifica `Microphone.granted(context)` su `request.voice` e, se manca, lancia `ActivityResultContracts.RequestPermission()` per `RECORD_AUDIO` (su «sì» `startVoice()`, su «no» `onMicDenied()` → `Microphone.DENIED`). `AssistantComposer` legge `Microphone.granted(context)` dentro `onClick` al momento del clic, non memorizzato in composizione. | `MicrophonePermissionTest` (+3: 3 rosse → 3 verdi) |
| **C7** | Medio | Sol M3 + Neon N-06 | PA-05 | `AssistantSettingsViewModel` serializza `applyModelStyle`, `saveModelStyle`, `setModel`, `setThinking` e la riapplicazione post-verifica con un unico `Mutex` (`styleLock`) e una generazione monotona (`styleGeneration`) che scarta scritture stantie. `saveAndVerify` legge `wasVerified` e `verifiedBefore` prima della verifica e applica lo stile solo a chiavi nuove quando i servizi già verificati non sono in «Su misura». Eliminato il busy-wait `compose.waitUntil` nelle prove senza `compose.setContent` di `ModelStyleWiringTest`. | `ModelStyleWiringTest` (+3: 3 rosse → 3 verdi) |
| **C8** | Medio | Sol M2 + Neon N-08 | PA-18 | `CopioneReceiver.Command.of` accetta coerentemente `op=status`, `op=off`, `op=on` + `copione=...`, e `copione=testo\|strumento\|errore\|spento`. `ProvaKeyStoreLock.mutex` (`app/src/diProva`) serializza `CopioneReceiver` e `KeysImportReceiver`. `CopioneState.fakeKeyProvider` salva il possesso (con `fakeKeyOurs`) **prima** di `saveFake`; `on` controlla `verified` (non solo `present`) e sceglie il primo servizio libero senza mai sovrascrivere chiavi reali (controllo difensivo anche in `EngineCopioneKeys.saveFake`); `off` rimuove la sentinella **prima** di spegnere il copione. | `CopioneTest` (+4: 4 rosse → 4 verdi) |
| **C9** | Medio | Neon N-05 | PA-08 | `PampaiLanguage.install` verifica su Android 13+ se l'app o il sistema sono già in italiano (`it-*`, prima di `applyDefault()`, usando `manager.systemLocales` e fallback a `Locale.getDefault()` + `Configuration` in Robolectric) e non scrive `applicationLocales` quando il telefono è già italiano (`it-IT`/`it-CH`). Aggiunta prova completa su API 31 (`en-rUS`) senza `LocaleManager`. | `ItalianOnEnglishPhoneTest` (+4: 2 rosse + 2 controlli verdi → 4 verdi) |

## Audit degli strumenti locali (C1) e nota su `AiKeyStore` (C8)

- **Audit C1 (72 strumenti locali in `RegistryBuilder.kt`):** verificati tutti i 13 gruppi locali (`ariaTools`, `calcTools`, `webTools`, `screenTools`, `clockTools`, `reminderTools`, `calendarTools`, `contactTools`, `notificationTools`, `systemTools`, `openTools`, `infoTools`, `musicTools`). L'unico strumento locale che esegue una scrittura persistente su un'app Pampa vera fuori dal ponte dei tool è **`musica_salva`** (`MusicaSalvaTool` → `FluidifyClient.custom(CMD_LIKE)` verso il pacchetto fisso `dev.pampa.fluidify`). Gli altri strumenti in `MusicTools.kt` sono letture della libreria, controlli effimeri di riproduzione (anche in `LockscreenPolicy.allowedTools`), `AudioManager` di sistema (`musica_volume`) o semplice apertura dell'Activity (`musica_apri`); tutti gli altri 57 agiscono solo sul DB/preferenze locali di PampAI o su API di sistema Android.
- **Scelta C8 su `AiKeyStore`:** verificati tutti i punti della UI e dell'engine che dipendono da `AiKeyStore` (`AssistantRuntime.enabled`, `ChatViewModel`, `AssistantSettingsViewModel`, `ConsentRoute`, `DualSttEngine`, `ModelSelection`, `ProviderFactory`): sia la UI sia `ProviderFactory.ordered` richiedono almeno un servizio `verified` nello store. Si è quindi mantenuta la chiave sentinella (`chiave-finta-del-copione`), blindandola con il lock condiviso `ProvaKeyStoreLock`, scrittura preventiva di `fakeKeyProvider`, rimozione prima dello spegnimento e scelta di un solo servizio libero (mai sovrascrittura di chiavi reali, verificate o meno).

## Esito delle prove rosse su `1f03060` (`6a45fde`)

Tutte le prove sono state eseguite sul codice con difese spente (comportamento di `1f03060`) tramite coda `gradle-slots`:

| Run `gradle-slots` | Modulo / Scope | Esito sul codice `1f03060` |
|---|---|---|
| `pampai-1b-c1-c9-rosso3` | `:feature-assistant` (`ItalianOnEnglishPhoneTest`, `MicrophonePermissionTest`, `ModelStyleWiringTest`) | **24 test, 8 falliti** — tutti gli 8 difetti attesi: C6 (3/3), C7 (3/3), C9 (`it-IT` e `it-CH`, 2/2); verdi i 2 controlli C9 (override non italiano e API 31). |
| `pampai-1b-c1-c9-rosso3` | `:app` (`CopioneTest`) | **18 test, 5 falliti** — tutti i 5 difetti attesi: C2 `ScriptedProvider.transcribe` (1/1) e C8 (4/4: `op=off`, chiave non verificata, ordine `fakeKeyOurs`/`saveFake`, ordine `off`). |
| `pampai-1b-c1-c5-rosso2` | `:core-assistant` (`ProvaLocalWritesTest`, `ProvaWritesTest`, `FreeOnlyStartupStepTest`, `FreeOnlyTest`) | **40 test, 16 falliti** — C1 (3/3), C5 (4/4), C4 (5/5), C2 (2/2), C3 runtime fallbacks (1/1), più C3 `ledger.reserve` andato in timeout per `ClassCastException` di MockK `spyk(BudgetLedger)` nel classloader Robolectric. |
| `pampai-1b-c3-rosso` | `:core-assistant` (`FreeOnlyTest` dopo sostituzione di `spyk(BudgetLedger)` con sottoclasse diretta `open class BudgetLedger`) | **11 test, 4 falliti** — C2 (2/2) e C3 (2/2) tutti falliti con `AssertionError` pulita sul difetto reale (`atteso ProviderAdmissionDenied, avuto: null` per C3 `ledger.reserve`); verde il controllo caso inverso C3. |

Nota tecnica trasparente sugli aggiustamenti delle prove rosse prima del verde:
1. In `ProvaLocalWritesTest`, `FluidifyClient.connect()` passa su `Dispatchers.Main`: nel primo giro rosso (`pampai-1b-c1-c5-rosso`, annullato) `runBlocking` sul main looper fermo di Robolectric andava in deadlock; spostando la chiamata su `Dispatchers.Default` con pompa del main looper (`shadowOf(Looper.getMainLooper()).idle()`), il test fallisce in modo deterministico sull'asserzione del difetto reale (`pampai-1b-c1-c5-rosso2`).
2. In `FreeOnlyTest` (C3 `ledger.reserve`), `spyk(BudgetLedger(w.db))` causava `ClassCastException` sulle continuazioni `suspend` in Robolectric; rendendo `open` la classe/metodo `BudgetLedger.reserve` e usando una sottoclasse anonima Kotlin, il test fallisce in modo pulito sul difetto reale (`pampai-1b-c3-rosso`).
3. Nel commit delle correzioni (`b80214a`), due fixture preesistenti sono state allineate ai nuovi requisiti senza indebolire alcuna asserzione: in `ModelStyleWiringTest` (`una chiave nuova dopo la scelta prende i modelli dello stile`) si azzera prima la chiave Groq del `setUp()` così da testare realmente una chiave **nuova** (C7); in `CopioneTest` (`una chiave che c'e' non si tocca`) si segna come verificata la chiave Gemini preesistente, mentre il caso non verificato è coperto dal nuovo test C8.

## Giro intero finale verde (`--rerun`)

Comando eseguito dalla coda `gradle-slots` (`pampai-1b-c1-c9-verde`, exit **0** in **6m 53s**, picco RAM 5439 MB):

```
:core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun
:app:testDebugUnitTest --rerun
:app:assembleDebug
:app:assembleProva
:app:processReleaseManifest
--continue --max-workers=2
```

Conteggi reali letti dai file `TEST-*.xml` freschi in `D:\pampai-build\f12-1b\*\test-results\testDebugUnitTest`:

| Modulo | Suite | Test | Falliti | Errori | Saltati |
|---|---:|---:|---:|---:|---:|
| `:core-assistant` | 77 | 507 | 0 | 0 | 0 |
| `:feature-assistant` | 23 | 114 | 0 | 0 | 0 |
| `:app` | 9 | 68 | 0 | 0 | 0 |
| **Totale** | **109** | **689** | **0** | **0** | **0** |

(+32 test rispetto ai 657 di `1f03060`; 0 falliti, 0 errori, 0 saltati; `lintVitalProva` verde.)

## Verifica APK, firma, R8 e manifest `release`

Nessun APK è stato installato su dispositivi o emulatori. Verifiche eseguite con `build-tools 37.0.0` (`apksigner`, `aapt2`):

| Artefatto | Dimensione | SHA-256 |
|---|---:|---|
| `D:\pampai-build\f12-1b\app\outputs\apk\debug\app-debug.apk` | 123.680.922 byte | `ab60d8a6fbb4c71788b438795b439e56a4ffa0bc8d4ca9b5c3c49bf5702c6b29` |
| `D:\pampai-build\f12-1b\app\outputs\apk\prova\app-prova.apk` | 17.263.089 byte | `98aacc395073358b0a332cef2dbbe1d383e384af0016d1bcfa8d3db16b889068` |

- **Firma (`apksigner verify --print-certs --verbose`):** entrambi **Verifies** (exit 0), schema v3, **1 firmatario identico** non-debug (`CN=Pampa, O=PampaStore, C=IT`), digest certificato SHA-256 `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`.
- **`app-debug.apk` (`aapt2`):** `package='dev.pampa.pampai.debug'`, `versionCode='11'`, `versionName='1.4.0'`, `debuggable=true`, `RECORD_AUDIO` presente, `localeConfig=@0x7f110001` presente; `CopioneReceiver`, `KeysImportReceiver` e `FaultReceiver` tutti presenti (`exported=true`, `android.permission.DUMP`).
- **`app-prova.apk` (`aapt2` + R8 `mapping.txt` 115.914.046 byte):** `package='dev.pampa.pampai.debug'`, `versionCode='11'`, `versionName='1.4.0-prova'`, **non** `debuggable`, `RECORD_AUDIO` presente, `localeConfig=@0x7f110001` presente; `CopioneReceiver` presente (`exported=true`, `android.permission.DUMP`), **`KeysImportReceiver` assente** (0 righe in manifest e `mapping.txt`), **`FaultReceiver` assente** (0 righe in manifest e `mapping.txt`); in `mapping.txt` presenti `ProvaWrites` (29 righe), `CopioneReceiver` (184), `ScriptedProvider` (63), `CopioneAi` (22), `ProvaKeyStoreLock` (3).
- **Manifest `release`** (`D:\pampai-build\f12-1b\app\intermediates\merged_manifest\release\processReleaseMainManifest\AndroidManifest.xml`): `package="dev.pampa.pampai"`, `RECORD_AUDIO` presente, `localeConfig` presente, `debuggable=false`, **`CopioneReceiver` assente**, **`KeysImportReceiver` assente**, **`FaultReceiver` assente**.

## Verifica N-10 (`PreRouter.kt` e `LockscreenPolicy.kt`)

Letti integralmente `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/prompt/PreRouter.kt` e `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/LockscreenPolicy.kt`: **nessun riferimento residuo** a `modello_avanzato` in entrambi i file.

## CLI esatta di `CopioneReceiver` (`debug` e `prova`)

Action: `dev.pampa.pampai.debug.COPIONE` · Package: `dev.pampa.pampai.debug` · Permesso: `android.permission.DUMP` (`exported="true"`). Tag logcat: `Copione`.

```bash
# Accendere un copione (forma breve o con op=on)
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione testo
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op on --es copione testo
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione strumento
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op on --es copione strumento
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione errore
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op on --es copione errore

# Spegnere il copione (rimuove prima la chiave finta se nostra, poi spegne il copione)
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es copione spento
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op off

# Stato (copione, stato chiavi senza valori, stato Aria e consenso)
adb shell am broadcast --include-stopped-packages -a dev.pampa.pampai.debug.COPIONE -p dev.pampa.pampai.debug --es op status
```
