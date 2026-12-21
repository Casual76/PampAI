# F12.pampai.27a · Tappe 1–6 — ricevute, invio, conti, ospite, fogli, impostazioni, consumi, variante di prova e build

## Adozione Fluid Engine `v4.0.0-r39.1` (`034738700`) e riattivazione prove MG-35 (21/12/2026)

Aggiornato il sottomodulo `engine/` dal tag `v4.0.0-r39` (`d5aacc8d`) al tag **`v4.0.0-r39.1`** (`034738700f238d0ca5ce8a461f2d7fd9118a73e8`, che corregge **MG-35**, **PS-04** ed **E-209** senza alcuna modifica manuale interna all'engine) nel commit **`9ee1f15d`**:
- Rimosso `@Ignore` da tutte e **3 le prove MG-35/R39.1** in `OspiteFotoTest.kt`: `nuovoSiNonPubblicaLaFotoVecchia`, `scartataDopoUnAltroMinutoNonResta`, `scartataConIndiceIlleggibileNonTorna`.
- Aggiornata `copiaDopoLaRevocaNonTorna` in `OspiteFotoTest.kt` per riflettere il comportamento più robusto di R39.1 (MG-35): la consegna tardiva dopo la revoca viene scartata da `AiAssistImageEditHost` prima ancora di restare in `assist_results` (attesa su `codec.allaScrittura` + verifica `db.assistResults().all().isEmpty()`, `copie() == 0` e `stato(op).risultato == null` prima e dopo il riavvio).
- Restano `@Ignore` solo le **2 prove di R40** (`senzaReteIlPostoDellAppResta` P-123 e `proporzioniChiesteAlServizio` P-124).

### Verifica completa su `9ee1f15d` (`v4.0.0-r39.1`, `-Ppampai.buildRoot=D:/pampai-build/f12-27a-r39`)

| Controllo | Esito |
|---|---|
| `OspiteFotoTest` isolato (`f27a-r391-ospite-foto2`, `--rerun`, exit 0, 76 s) | **PASS** — **50 prove (48 eseguite verdi, 0 rosse, 0 errori, 2 saltate R40)** |
| Suite completa 3 moduli (`f27a-r391-suite-3mod`, `--rerun` dopo ciascun task, exit 0, 8m 47s) | Dagli XML freschi: `:app` **214** (28 file), `:core-assistant` **1.863** (203 file, **2 saltate** R40 — scese da 5 a 2), `:feature-assistant` **1.006** (125 file) — **3.083 prove totali (356 XML), 0 rosse, 0 errori, 2 saltate** |
| `lintDebug` 3 moduli (`f27a-r391-lint-3mod`, exit 0, 6m 47s) | **PASS — 0 errori, 0 avvisi nuovi** (`:app` 41/1, `:core-assistant` 46/0, `:feature-assistant` 39/2 — identici alla Tappa 6) |
| `:app:assembleDebug` + `:app:verificaMetodiDexDebug` (`f27a-r391-apks`, exit 0) | **PASS** — `D:/pampai-build/f12-27a-r39/app/outputs/apk/debug/app-debug.apk` (**203.167.651 byte**, SHA-256 `cc03ace63d2727f56c7f6c0d14e3f2c4e3e90aabd0878b603c929fc8f001103c`); DEX max totale **28.949** (`FPREngine.<clinit>`, soglia 60.000), max `dev.pampa` **12.272** (`PampaiDatabase_Impl...onValidateSchema`, soglia 20.000) |
| `:app:assembleProva` + `lintVitalProva` + `:app:verificaMetodiDexProva` (`f27a-r391-apks`, exit 0, 5m 50s) | **PASS** — `D:/pampai-build/f12-27a-r39/app/outputs/apk/prova/app-prova.apk` (**65.983.788 byte**, SHA-256 **`354a89bf60ccb59f53c7a93fb809fd1b1aa10417e97fa0a115ed1912c3195bbc`**); `jarsigner -verify`: **`jar verified.`**; `lintVitalProva`: **PASS**; DEX max totale **11.562** (`AiOrchestrator.askInternal`, soglia 60.000), max `dev.pampa` **6.348** (`ResearchRunner.runTranche`, soglia 20.000) |
| Invarianti (`engine/` pulito su `v4.0.0-r39.1`, `core-assistant/schemas/` Room v18 invariata, `git diff --check`) | **PASS** — zero file modificati dentro `engine/`, nessun push, nessun dispositivo toccato |

---

## Tappa 6 — Variante di prova, integrazione, prove finali e build `debug`/`prova` (21/12/2026)

Base `584360e0`, engine R39 `d5aacc8d` in sola lettura, Room ferma alla v18 senza migrazioni né cambi schema. Istruzioni: [F27a-tappa6-r39.md](F27a-tappa6-r39.md), [F27a-brief.md](F27a-brief.md) (§ 9 tappa 6 e § 10) e [brief-comune.md](brief-comune.md).
Completa la Consegna 3 lato codice e build (collaudo su Tab S9 rimandato all'adozione del tag engine **R39.1**):
- **Ritocco minore Tappa 5 (`PhotoEditSettings.kt`):** spostata la lettura `store.fingerprint(ProviderId.GEMINI)` dentro `KeyStoreWriteLock.mutex.withLock` in `currentGeminiKeySince`, così impronta e stato fatturazione vengono letti atomicamente sotto lo stesso lock (allineato a `ModelliFoto.kt` e `TranscriptionBilling.kt`).
- **Variante di prova (`CopioneAi.kt`, `ScriptedProvider.kt`):** `CopioneAi.decorate` non nasconde più `ImageEditProvider` dietro `ChatProvider by real`: quando `provider is ImageEditProvider` (Gemini, OpenRouter) e il copione è acceso restituisce `ScriptedImageProvider : ScriptedProvider, ImageEditProvider` (mai per Groq/Mistral; a copione spento restituisce `=== real`). Con copione acceso:
  - `listModels()` conserva `savedCatalogue()` se presente; quando manca espone modelli foto offline coerenti nel campo `ModelCatalogue.image` (`gemini-3.1-flash-lite-image` su Gemini; `copione/foto-gratis:free` con tutte e 7 le voci `pricing = 0.0` e `copione/foto-prezzo-ignoto` su OpenRouter; vuoto su Groq/Mistral).
  - `editImage(request)` **non chiama mai `real` né la rete** ma attraversa l'intero ciclo pubblico di `engine-ai` (`ProviderExecutionContext`, `beforeDispatch`, `beforeAttempt` con rifiuto/eccezione senza chiamare `afterAttempt` sull'osservatore rifiutato, `ProviderTransportStart.onDispatch` che scrive `dispatchAtMillis` in Room, `MAY_HAVE_DISPATCHED`, simulazione di `LENTO`/`LENTISSIMO` con `pause` iniettabile e cancellabile, `ERRORE` 503, `LIMITE_BREVE` 20 s / `LIMITE` 75 s / `LIMITE_GIORNO` 432 s via `AiErrorMapper.map(429, ...)`, `CHIAVE` 401, `RETE` `AiError.Network` con `MAY_HAVE_DISPATCHED`, e PNG sintetico valido RGB 8 bit privo di metadati EXIF/GPS/XMP che conserva le proporzioni dell'ingresso, chiudendo sempre `afterAttempt` in `withContext(NonCancellable)`).
- **Iniettore di guasti (`FaultyProvider.kt`, `FaultInjector.kt`):** reso `FaultyProvider` `open` e introdotto `FaultyImageProvider : FaultyProvider, ImageEditProvider` quando `FaultInjector` è armato su un `ImageEditProvider` (delega `editImage` a `real` senza nasconderlo; a riposo restituisce `=== real`; su Groq/Mistral non espone `ImageEditProvider`).
- **Le 4 prove richieste dalla Tappa 6**, tutte viste **rosse prima della protezione reale** e poi **verdi**: `copioneFotoSenzaReteConBudget`, `jpeg50MpConMaschera`, `altraAppNonLeggeNeRitiraLaCopia` e `riavvioConCopiaERilascioDoppio`.

Nessun dispositivo, nessuna installazione, nessuna chiave vera, nessun invio di rete reale, nessun push, `local.properties` mai letto né stampato.

### Verifica

| Controllo | Esito |
|---|---|
| Suite completa 3 moduli su `da2b5f57`, dagli XML freschi (`f27a-t6-rev1-suite2`, `--rerun` dopo ciascuno dei tre task, exit 0, 5m 46s) | `app` 214 (28 file), `core-assistant` 1.863 (203 file, **5 saltate** R39.1/R40 in `OspiteFotoTest`), `feature-assistant` 1.006 (125 file) — **3.083 prove totali (356 file XML), 0 rosse, 0 errori, 5 saltate** (+4 nuove rispetto a Tappa 5) |
| Regressioni e invarianti negli XML freschi (`f27a-t6-rev1-suite2`) | Tutte verdi: le 4 prove nuove (`CopioneFotoTest` 1/1, `PampaiAssistHostFotoTest` 1/1, `FotoIntegrazioneTest` 2/2), `DataStartupWiringTest` (9/9), `PromptTokenBudgetTest` (2/2), `StrictToolExecutionTest` (5/5), `.6d` (`TakenBackTest` 32/32, `EmptyPageTest` 73/73, `FotoConcorrenzaTest` 1/1), Notes (`NotesCorrectionTest` 11/11 + tutte le 9 suite `Transcribe*`), dettatura (`AssistDictationEndToEndTest` 18/18, `SessionDictationRuntimeTest` 12/12, `LiveDictationFormatterTest` 6/6) e import (`AssistChatImportEndToEndTest` 29/29, `PampaiAssistHostTest` 8/8, `AssistImportUiTest` 4/4) |
| `lintDebug` 3 moduli su `da2b5f57`, dagli XML freschi (`f27a-t6-rev1-lint`, exit 0, 1m 38s) | **0 errori, 0 avvisi nuovi nei file toccati**. Totali identici alla Tappa 5: `app` 41 avvisi, `core-assistant` 46 avvisi, `feature-assistant` 39 avvisi |
| `:app:assembleDebug` + `:app:verificaMetodiDexDebug` su `da2b5f57` (`f27a-t6-rev1-apks`, exit 0) | **PASS** — APK `D:/pampai-build/f12-27a-r39/app/outputs/apk/debug/app-debug.apk` (187.976.339 byte / 179,27 MiB, 27 DEX, SHA-256 `84e7844621e700da3b768f7e99b391da2a9a7420af5a3ba3e989735b76657ae6`); da `dex-metodi/debug.txt`: max totale **28.949** unità (`Lorg/bouncycastle/pqc/crypto/falcon/FPREngine;-><clinit>` [classes27.dex], soglia 60.000), max `Ldev/pampa/` **12.272** unità (`PampaiDatabase_Impl$createOpenDelegate$_openDelegate$1;->onValidateSchema` [classes7.dex], soglia 20.000) |
| `:app:assembleProva` + `lintVitalProva` + `:app:verificaMetodiDexProva` (R8) su `da2b5f57` (`f27a-t6-rev1-apks`, exit 0, 3m 02s complessivi) | **PASS** — APK `D:/pampai-build/f12-27a-r39/app/outputs/apk/prova/app-prova.apk` (**65.983.784 byte / 62,93 MiB**, 1 `classes.dex`, SHA-256 **`16d0f60a5695ec9b6dbc7563cc272ce9d6841a0d8fd823ad15bad2e1d27072b5`**); firma JAR presente (`META-INF/CERT.SF`, `META-INF/CERT.RSA`, certificato pubblico coincidente con `AiAssistPolicy.PampaCertSha256`); in `classes.dex` R8 conserva `ScriptedImageProvider`, `ScriptedProvider`, `CopioneAi`, `CopioneReceiver`, `OspiteFoto`, `ConfermaFotoActivity` ed esclude `FaultInjector`/`FaultyImageProvider`; da `dex-metodi/prova.txt`: max totale **11.562** unità (`AiOrchestrator;->askInternal` [classes.dex], soglia 60.000), max `Ldev/pampa/` **6.348** unità (`ResearchRunner;->runTranche` [classes.dex], soglia 20.000) |
| Revisione indipendente (2º giro, Gemini 4 Neon `xhigh` su `da2b5f57`) | **REGGE**: tutti e 5 i rilievi della 1ª revisione (2 importanti su `CopioneFotoTest` + 3 minori su `ScriptedProvider` e `OspiteKit`/`FotoIntegrazioneTest`) chiusi; **0 bloccanti, 0 importanti**, 2 note minori non bloccanti (rami `VP8X`/`VP8 ` non esercitati a runtime e asserzione `<= maxSide` sul panoramico 12:1; commento `targetSize` fino a 20:1) |
| Invarianti (`git diff --check 584360e0..da2b5f57`, `engine/`, `core-assistant/schemas/`, `strictToolExecution`) | Puliti e invariati: 0 file toccati in `engine/` (fermo su `d5aacc8d`, `v4.0.0-r39`), 0 cambi in `core-assistant/schemas/` (Room resta v18), `strictToolExecution = true` intatto su tutti i percorsi orchestratore (`AssistExecutor.kt:392`, `AssistantEngine.kt:1067`, `AssistantEngine.kt:1922`) |

### Commit

| Commit | Cosa |
|---|---|
| `0e041be9` | Ritocco minore Tappa 5 in `PhotoEditSettings.kt`: `store.fingerprint(ProviderId.GEMINI)` spostato dentro `KeyStoreWriteLock.mutex.withLock` |
| `38a80e42` | Supporto `ImageEditProvider` in `CopioneAi.kt`, `ScriptedProvider.kt` (`ScriptedImageProvider`, catalogo foto offline e ciclo di vita pubblico `engine-ai`), `FaultyProvider.kt` (`FaultyImageProvider`), `FaultInjector.kt`; aggiunta dipendenza `testImplementation` Room in `app/build.gradle` e prova `copioneFotoSenzaReteConBudget` (`CopioneFotoTest.kt`) |
| `5d9d5cb9` | Prove di integrazione Android reali `jpeg50MpConMaschera` e `riavvioConCopiaERilascioDoppio` (`FotoIntegrazioneTest.kt`) |
| `c0b9dc0f` | Prova di isolamento cross-UID `altraAppNonLeggeNeRitiraLaCopia` attraverso `PampaiAssistHost` non modificato e `AiAssistResultProvider` reale (`PampaiAssistHostFotoTest.kt`) |
| `b505e27e` | Primo rapporto della Tappa 6 |
| `da2b5f57` | Chiusura dei 5 rilievi della 1ª revisione di Tappa 6: guardia OOB `i + 4 > b.size` su JPEG malformati `FF FF`, `maxLongSide` 512 px su rapporti > 8:1 e lettura header WebP (`VP8X`/`VP8L`/`VP8 `) in `ScriptedProvider.kt`; cancellazione deterministica `Copione.LENTO` con `pauseHook` (`dispatchAtMillis`, `MAY_HAVE_DISPATCHED`, `chargedRequests = 1`, riga `usage_events` `INCERTO`/`interrotta`/`costUsd = null`), copertura completa di JPEG rettangolari > 256 px, WebP, panoramico, JPEG tronco, rollback multi-observer, `state.calls == 0`, `onDispatch`/`afterAttempt` in errore e `FaultyImageProvider` OpenRouter + guasto chat in `CopioneFotoTest.kt`; dimensioni reali `1_600×1_250` nel descrittore maschera in `OspiteKit.kt` / `FotoIntegrazioneTest.kt` |

### Com'è fatto

| File | Cosa fa |
|---|---|
| `core-assistant/.../assist/foto/PhotoEditSettings.kt` | In `currentGeminiKeySince`, esegue `store.fingerprint(ProviderId.GEMINI)` e `store.billing(ProviderId.GEMINI)` nella stessa sezione critica `KeyStoreWriteLock.mutex.withLock` |
| `app/src/diProva/.../prova/CopioneAi.kt` | Quando `provider is ImageEditProvider` e il copione è acceso restituisce `ScriptedImageProvider` (altrimenti `ScriptedProvider`; a copione spento `=== provider`); espone un costruttore `internal` con `pause` iniettabile mantenendo intatto `CopioneAi(state) { ... }` |
| `app/src/diProva/.../prova/ScriptedProvider.kt` | `ScriptedProvider` reso `open`; `listModels()` conserva `savedCatalogue()` o espone i modelli foto offline per `GEMINI` e `OPENROUTER` (gratuito verificato + prezzo ignoto); `ScriptedImageProvider : ScriptedProvider, ImageEditProvider` esegue `editImage` offline con ciclo completo `beforeDispatch` → `beforeAttempt` → `ProviderTransportStart.onDispatch` → esito per `Copione` → `afterAttempt` in `NonCancellable`, generando PNG sintetici validi senza metadati con proporzioni preservate da PNG, JPEG (protetto contro tronchi `FF FF`) e WebP (`VP8X`/`VP8L`/`VP8 `) |
| `app/src/debug/.../debug/FaultyProvider.kt`, `FaultInjector.kt` | `FaultyProvider` reso `open`; `FaultyImageProvider : FaultyProvider, ImageEditProvider` preserva `ImageEditProvider` delegando `editImage` a `real` quando un guasto è armato su un provider foto |
| `app/build.gradle` | Aggiunge solo `testImplementation libs.room.runtime` e `testImplementation libs.room.ktx` per consentire l'uso di Room reale nelle prove unitarie di `:app` (zero impatto sugli APK) |
| `app/src/testDebug/.../prova/CopioneFotoTest.kt` | Prova `copioneFotoSenzaReteConBudget` su `CopioneAi`, `ScriptedImageProvider`, `FaultInjector`, `ProviderFactory`, `ModelliFoto`, `InvioFoto`, `RuntimeBudgetCoordinator.photo(...)` e `PampaiDatabase` (ciclo di vita multi-observer, errori di `onDispatch`/`afterAttempt`, formati PNG/JPEG/WebP/panoramico/tronco, cancellazione deterministica `LENTO`, budget e `FaultyImageProvider` Gemini/OpenRouter) |
| `core-assistant/src/test/.../foto/FotoIntegrazioneTest.kt`, `OspiteKit.kt` | Prove `jpeg50MpConMaschera` (`@GraphicsMode(NATIVE)`, codec Android reale 50 MP + EXIF/GPS/XMP + maschera 1.600×1.250 + telemetria memoria/tempi) e `riavvioConCopiaERilascioDoppio` (grafo `@Inject` `PampaiAssistHosting`, `DataStartup`, `WorkManager` `ModificaFotoWorker`, `noBackupFilesDir/results/edit/`, riavvio a freddo e doppio `image_edit_release`) |
| `app/src/test/.../assist/PampaiAssistHostFotoTest.kt` | Prova `altraAppNonLeggeNeRitiraLaCopia` su `PampaiAssistHost` reale, `AiAssistResultRegistry` + `AiAssistResultProvider` reali e `ShadowBinder.setCallingUid` con 3 UID distinti e stessa firma (Gallery, Keyboard, Notes) |

### Cosa copre ogni prova (4 richieste dal § 9 tappa 6)

Tutte e 4 le prove richieste sono state viste **rosse prima della protezione reale** (senza cambiare le costanti delle prove) e poi **verdi** nella suite finale `f27a-t6-rev1-suite2`.

| # | Prova (classe) | Cosa copre | Come è stata vista rossa |
|---|---|---|---|
| 1 | `copioneFotoSenzaReteConBudget` (`CopioneFotoTest`) | Decorazione `ImageEditProvider` solo per Gemini/OpenRouter (mai Groq/Mistral) e `=== real` a copione spento; catalogo offline `listModels()` (Gemini + OpenRouter gratuito e prezzo ignoto, `savedCatalogue()` preservato); ciclo di vita multi-observer (`beforeAttempt` denial al 2° observer con rollback `NOT_DISPATCHED` solo sul 1° e `state.calls == 0` sotto `LIMITE_BREVE`, errori in `onDispatch` e `afterAttempt` con `ProviderObserverFailure` e preservazione di `AiError.Server(503)` nei `suppressed`); formati reali PNG, JPEG rettangolari > 256 px, panoramico 12:1, WebP e JPEG tronco `FF FF`; percorso reale `ProviderFactory` + `ModelliFoto` + `InvioFoto` + `RuntimeBudgetCoordinator.photo` + `PampaiDatabase` con 0 chiamate su `AiHttp` e `real` su `TESTO` (Gemini `STIMATO` + OpenRouter `GRATUITO`), `ERRORE` (503), `CHIAVE` (401), `RETE` (`MAY_HAVE_DISPATCHED`, `OrigineCosto.INCERTO`), `LENTO` (cancellazione deterministica tramite `pauseHook` con `dispatchAtMillis != null`, `MAY_HAVE_DISPATCHED`, `chargedRequests = 1` e riga `usage_events` `INCERTO`/`interrotta`/`costUsd = null`), `LIMITE_BREVE` (429 + `retryAfterMillis` + `aria_cooldowns` + `rateLimited=true` + 2ª chiamata verde), `LIMITE` (75 s), `LIMITE_GIORNO` (432 s); `FaultInjector` armato su Gemini e OpenRouter preserva `ImageEditProvider` (e mantiene il guasto chat `AiError.Server` su `complete`), catena con `CopioneAi`, e spento torna `=== real` | Eseguita **prima** di modificare `CopioneAi`, `ScriptedProvider`, `FaultyProvider` e `FaultInjector` (`f27a-t6-red-copione`, exit 1): `AssertionError` su `scriptedGemini is ImageEditProvider` |
| 2 | `jpeg50MpConMaschera` (`FotoIntegrazioneTest`) | JPEG sintetico reale 8.000 × 6.250 px (50 MP, ≤ 20 MiB) con metadati GPS (`43°46'10.56"N, 11°15'20.88"E`), EXIF (`Make`, `Model`, `UserComment`, `DateTime`) e APP1 XMP + maschera PNG 1.600 × 1.250 (≤ 4 MiB, descrittore `1_600×1_250`, rapporto 32:25 esatto) attraverso `OspiteFoto` + `AiAssistImageEditHost` + `AiAssistBitmapImageCodec` + `InvioFoto` + `GeminiProvider` su server locale: verifica ≤ 16 MP e ≤ 20 MiB, zero GPS/EXIF/XMP (sia con `android.media.ExifInterface` sia su byte grezzi e segmenti JPEG APP1) sia nei byte inviati sia nella copia finale, correttezza pixel compositing fuori/dentro maschera, pulizia totale di `noBackupFilesDir/image-edit/in/`, zero storia, misure Java/native heap e tempi | Iniettato temporaneamente un marker `Exif\0\0` nell'encoder in `OspiteFoto.kt` (`f27a-t6-red-50mp-riavvio2`, exit 1): `AssertionError: byte inviati al modello: nessun marker/stringa 'Exif??' nei byte grezzi` |
| 3 | `altraAppNonLeggeNeRitiraLaCopia` (`PampaiAssistHostFotoTest`) | Completa una modifica foto per MyCloud Gallery (`UID 10300`) attraverso `PampaiAssistHost` reale e `AiAssistResultRegistry` + `AiAssistResultProvider` reali; verifica con `ShadowBinder.setCallingUid` che app ammesse con la **stessa firma** ma UID diverso — Fluid Keyboard (`UID 10200`, anch'essa con `ScopeImageEdit`) e Pampa Notes (`UID 10400`) — non possano né leggere (`openFile` → `SecurityException`, `getType`/`query` → `null`, `image_edit_status` → `known=false`/`not_authorized`) né ritirare/rilasciare (`image_edit_release`, `result_release`, `image_edit_cancel` → 0), e che la copia di Gallery resti integra su disco/indice e leggibile dal solo `UID 10300` | Aggirato temporaneamente `packagesForUid` in `PampaiAssistHost.kt` (`f27a-t6-red-uid2`, exit 1): `ComparisonFailure: Keyboard non vede la modifica di Gallery expected:<[fals]e> but was:<[tru]e>` |
| 4 | `riavvioConCopiaERilascioDoppio` (`FotoIntegrazioneTest`) | Costruzione del grafo vero `@Inject` `PampaiAssistHosting` + `DataStartup` (`DatabaseStartupStep` + `RiconciliazioneFoto`) + `WorkManager` (`ModificaFotoWorker`) + `AiAssistContentFileReader` + `noBackupFilesDir/results/edit/` su DB Room su file: verifica assenza foto prima di `DataStartup.usable`, completamento modifica Gallery (ricevuta `done`, `assist_results`, file fisico, `usage_events`), smontaggio completo e ricostruzione a freddo di un nuovo `PampaiAssistHosting` sullo stesso DB/cartella (di nuovo non esposto prima di `DataStartup.usable`, esposto dopo), riconsegna via `image_edit_status` entro 1 ora con stesso SHA-256 e byte integri, primo `image_edit_release` che elimina file fisico e riga `assist_results` conservando `usage_events` e ricevuta (`spent=true, released=true`), secondo `image_edit_release` idempotente (`released=0`, senza errori), e poi `openFile` → `FileNotFoundException` e `image_edit_status` → `result_gone` | Disabilitato temporaneamente `PampaiResultIndex.all()` (`emptyList()`, `f27a-t6-red-50mp-riavvio2`, exit 1): `AssertionError: dopo il riavvio image_edit_status riconsegna la copia entro 1 ora: {..., "failure":{"error":"result_gone"}}` |

### Misure di `jpeg50MpConMaschera` (codec Android reale in Robolectric `@GraphicsMode(NATIVE)`, su `da2b5f57`)

| Voce | Corsa isolata (`f27a-t6-rev1-green2`) | Suite completa 3 moduli (`f27a-t6-rev1-suite2`) |
|---|---|---|
| Ingresso JPEG 50 MP (8.000 × 6.250 px, EXIF + GPS + XMP) | 316.796 B (309,4 KiB) | 316.796 B (309,4 KiB) |
| Maschera PNG (1.600 × 1.250 px, 32:25) | 10.794 B (10,5 KiB) | 10.794 B (10,5 KiB) |
| Byte inviati al modello (ritaglio 1K, 0 EXIF/GPS/XMP) | 16.605 B (16,2 KiB), **1.421 × 1.137 px = 1,62 MP** | 16.605 B (16,2 KiB), **1.421 × 1.137 px = 1,62 MP** |
| Copia finale consegnata (`inSampleSize = 2`, 0 EXIF/GPS/XMP) | 105.131 B (102,7 KiB), **4.000 × 3.125 px = 12,50 MP** | 105.131 B (102,7 KiB), **4.000 × 3.125 px = 12,50 MP** |
| Tempo totale end-to-end | **839 ms** | **846 ms** |
| Java heap (prima → picco → dopo → dopo GC) | 94,0 → **167,5** (+73,5) → 167,5 → 94,2 MiB | 235,7 → **346,3** (+110,6) → 346,3 → 235,6 MiB |
| `Debug.getNativeHeapAllocatedSize()` (prima → picco → dopo → dopo GC) | 94,4 → **167,5** → 167,5 → 94,2 MiB *(nota 1)* | 235,9 → **346,3** → 346,3 → 235,6 MiB *(nota 1)* |

*(Nota 1: su Robolectric JVM `ShadowDebug.getNativeHeapAllocatedSize()` riflette l'heap JVM e non l'allocatore nativo Skia di ART; la misura del native heap reale su Android resta da verificare sul Tab S9 nel collaudo post-R39.1. In entrambe le corse dopo GC la memoria torna identica al valore iniziale.)*

### Fallimenti incontrati

1. **MockK `wasNot Called` sulla proprietà delegata `id` (`f27a-t6-green-copione`, exit 1):** `CopioneFotoTest` verificava `verify { geminiReal wasNot Called }`, ma `ScriptedProvider : ChatProvider by real` legge `real.id`. Sostituito con `coVerify(exactly = 0)` su tutti i metodi operativi di `real` (`editImage`, `listModels`, `complete`, `transcribe`, `stream`) mantenendo `verify { http wasNot Called }`; `f27a-t6-green-copione2` verde 68/68 in 47s.
2. **Errori di compilazione in `FotoIntegrazioneTest` (`f27a-t6-red-50mp-riavvio`, exit 1):** `android.media.ExifInterface` espone `getLatLong(FloatArray)` (non `latLong` di AndroidX), `OspiteKit.presa` non accetta `mime` (sostituito con `modifica(..., mime = "image/jpeg")`) e `AiAssistImageEdit.receiptKey` è `internal` all'engine (sostituito con lettura da `db.imageEdits().receipts()`). Compilato e visto rosso su entrambe le prove in `f27a-t6-red-50mp-riavvio2`.
3. **Setup `PampaiAssistHostFotoTest` (`f27a-t6-red-uid` e `f27a-t6-green-uid`, exit 1):** (a) la prima corsa rossa mancava `texts = AiAssistTextChats(app.chats)` nella `PampaiAssistHosting.build` del test (protocollo 5 richiede `supportsHistory`, dando `needs_update` prima della verifica UID); aggiunto `texts` e rieseguita la corsa rossa genuina `f27a-t6-red-uid2` (fallita esattamente su `Keyboard non vede la modifica di Gallery`); (b) la prima corsa verde usava `"dev.pampa.notes"` invece del pacchetto reale di Pampa Notes in `AiAssistPolicy.DEFAULT` (`"dev.pampa.pampanotes"`); corretto e passato verde in `f27a-t6-green-uid2` (33s).
4. **Soglia bytecode 64 KB su `CopioneFotoTest` dopo l'estensione del 1º giro di revisione (`f27a-t6-rev1-green2`, exit 1):** l'ampliamento di `copioneFotoSenzaReteConBudget` ha superato il limite JVM di 64 KB del metodo `invokeSuspend` (`MethodTooLargeException`). Risolto estraendo due helper `private suspend fun` (`verificaCicloVitaEFormati` e `verificaFaultInjectorEPause`) in `CopioneFotoTest.kt`; verde in `f27a-t6-rev1-green3` (40s).
5. **Singoli `AccessDeniedException` transitori su Windows DataStore (`f27a-t6-suite-finale` su `ResearchSchedulerTest`, `f27a-t6-rev1-suite` su `PhotoEditSettingsTest`):** in entrambe le prime corse complete, `OkioStorageConnection.writeScope` su `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` in `%TEMP%` ha incontrato un blocco momentaneo di Windows NTFS. Entrambe le riesecuzioni complete con `--rerun` su tutti e 3 i moduli (`f27a-t6-suite-finale2` su `c0b9dc0f` e `f27a-t6-rev1-suite2` su `da2b5f57`) sono passate verdi al 100% (**3.083/3.083**, 0 fallimenti, 0 errori, 5 saltati R39.1/R40).

### Scostamenti dal brief

- **`app/build.gradle` (`testImplementation libs.room.runtime` e `libs.room.ktx`):** aggiunte solo in `testImplementation` (come già in `feature-assistant/build.gradle`) per permettere a `CopioneFotoTest` e `PampaiAssistHostFotoTest` di usare `PampaiDatabase` vero in memoria; zero impatto sugli APK `debug`, `prova` o `release`.

### Non verificato / Cosa resta per il collaudo sul Tab S9 (dopo engine R39.1)

- **Chiusura codice Tappe 1–6 completata (`REGGE`)** sul ramo `f12/27a-modifica-foto` (albero pulito, nessun push).
- **Adozione di Fluid Engine R39.1** (pronta sul thread `Fluid engine v4`, commit `034738700`, in attesa di via libera per il tag `v4.0.0-r39.1`): appena pubblicata, aggiornare il submodulo `engine/` e togliere `@Ignore` dalle 3 prove MG-35/R39.1 in `OspiteFotoTest` (lasciando saltate solo le 2 prove di R40 / P-123).
- **Collaudo su Tab S9** (fuori perimetro Tappa 6, dopo l'adozione di R39.1 e nella finestra concordata):
  - installazione della sola variante `prova` firmata `dev.pampa.pampai.debug` (SHA-256 `16d0f60a5695ec9b6dbc7563cc272ce9d6841a0d8fd823ad15bad2e1d27072b5` su R39, poi ricompilata su R39.1), `--user 0`, **mai** toccare `dev.pampa.pampai`;
  - collaudo multi-processo con MyCloud Gallery di sviluppo / client P-32 ammesso e copione acceso: primo consenso («PampAI di prova»), notifica spenta e accesa, porta diretta P-113 e notifica di ripiego, blocco schermo, Home, rotazione, TalkBack, morte separata di app e ospite, `ModificaFotoWorker` reale, revoca live, stato, scadenza 1 ora, isolamento UID fra processi reali e doppio rilascio;
  - misura su ART reale del **native heap Skia** su foto reale 50 MP con maschera e verifica visiva/contrasto con vetro liquido;
  - eventuale **singolo invio pagato I2** (copione spento, `gemini-3.1-flash-lite-image` 1K ~0,04 USD) solo dopo ricontrollo di disponibilità/listino/rapporti d'aspetto e consegna della chiave tramite `request_secret`.

### Dove attaccare per primi in revisione

1. **`ScriptedImageProvider.editImage` (`app/src/diProva/.../ScriptedProvider.kt`):** verificare che la sequenza `beforeDispatch` → `beforeAttempt` → `ProviderTransportStart.onDispatch` → `simulateEdit` → `afterAttempt` (`NonCancellable`) rispecchi fedelmente `ProviderWireAttempt` in ogni caso limite (rifiuto al 1° o 2° osservatore, eccezione in `onDispatch`, cancellazione durante `pause` di `LENTO`/`LENTISSIMO`, eccezione di `afterAttempt` avvolta in `ProviderObserverFailure` senza perdere l'eccezione originaria, nessun incremento di `state.calls` se `beforeAttempt` nega).
2. **`ScriptedProvider.listModels()` e `CopioneAi.decorate`:** verificare che `COPIONE_ROUTER_FREE_IMAGE_MODEL` rispetti tutte le 7 voci di `ModelCatalog.imagePrices` (`AiFreeOnly.isFreeImage == true`), che `COPIONE_ROUTER_UNKNOWN_IMAGE_MODEL` risulti `CostUnknown`, che `savedCatalogue()` non venga mai sovrascritto quando presente, e che `CopioneAi.decorate` / `FaultInjector.decorate` restituiscano `=== real` a copione/guasti spenti e non espongano mai `ImageEditProvider` su Groq/Mistral.
3. **Codifica PNG sintetica in `ScriptedImageProvider`:** verificare la conformità RFC 2083 (IHDR + zlib IDAT + IEND + CRC32), l'assenza di qualsiasi chunk metadati e il mantenimento delle proporzioni entro `AiAssistCompositor.AlignTolerance` (2%) anche su ritagli non quadrati.
4. **Isolamento UID in `PampaiAssistHostFotoTest` e riavvio a freddo in `FotoIntegrazioneTest`:** verificare che `riavvioConCopiaERilascioDoppio` eserciti effettivamente il costruttore `@Inject` di `PampaiAssistHosting`, `DataStartup` (`DatabaseStartupStep` + `RiconciliazioneFoto`), `WorkManager` (`ModificaFotoWorker`), `noBackupFilesDir/results/edit/` e un DB Room su file chiuso e riaperto; e che `altraAppNonLeggeNeRitiraLaCopia` usi il `PampaiAssistHost` non modificato e verifichi sia app con `ScopeImageEdit` (Keyboard) sia senza (Notes) con la stessa firma.
5. **Ritocco `PhotoEditSettings.currentGeminiKeySince`:** verificare che il `return@withLock null` dentro `KeyStoreWriteLock.mutex.withLock` conservi la semantica esatta (`null` quando manca impronta, `updatedAtMillis` altrimenti) senza deadlock con altre coroutine che usano `KeyStoreWriteLock`.

---

## Tappa 5 — Impostazioni, App che usano PampAI, Consumi, strumento `consumo` (N9) e grafo foto (21/12/2026)

Base `6c965942`, engine R39 `d5aacc8d` in sola lettura, Room ferma alla v18 senza migrazioni né cambi schema. Istruzioni: [F27a-tappa5-r39.md](F27a-tappa5-r39.md), [F27a-brief.md](F27a-brief.md) e [brief-comune.md](brief-comune.md).
Completa la Consegna 2:
- **Impostazioni → Modelli → Modifica delle foto** (`SettingsPage.PHOTO_EDIT`, deep link `"foto"` / `"modifica-foto"`, visibile in «Configurazione» anche senza chiavi e trovabile nella ricerca): scelta manuale unica su `PampaiSettings.photoEdit` (mai autoselezione), costo indicativo con virgola italiana, richiesta fatturazione Gemini alla scelta se `AiKeyBilling.Unknown` (riuso `billingFor`/`setBilling` e dialogo di `TranscriptionModels.kt`), `billing_detail` aggiornato, avviso 429 Gemini senza diagnosi automatica, blocco limiti globali del Profilo con navigazione sicura a `ProfilePage.UPDATES`, blocco «Solo modelli gratuiti» senza spegnerlo automaticamente e avviso notifiche spente con ricontrollo su `ON_RESUME`.
- **App che usano PampAI**: sezione «Modifica delle foto» per le app ammesse a `ScopeImageEdit` (MyCloud Gallery e Fluid Keyboard) con «Consenti» / «Chiedi» / «Nega» tramite `AssistRevocationCoordinator.changeImageEditConsent` e avviso revoca live (`NotificheFoto.AVVISO_REVOCA`), banner notifiche con `ON_RESUME`, limite giornaliero modificabile «Fino a 30 modifiche in 24 ore» salvato in `RegoleFoto` su `Dispatchers.IO`, ed elenco dei sì H4 foto (`foto/`) con tasto «Chiedi di nuovo» singolo (confronta `approvedAtMillis`, separato da Notes e dalla sua pulizia).
- **Consumi e strumento `consumo` di Aria (N9)**: aggregazione onesta condivisa (`UsageCostTotals` + `UsageAmounts`) per tutte e 5 le origini di costo (`DICHIARATO`, `STIMATO`, `GRATUITO`, `IGNOTO`, `INCERTO`), nessuna assimilazione di costi non noti/da verificare a zero né fusione di stime in importi dichiarati, tipo `IMAGE_EDIT` mostrato come «modifica foto», nessuna voce foto in `assist_history`, `memories` o `conversations`.
- **Collegamento del grafo foto**: costruzione pigra di `OspiteFoto` nel grafo definitivo di `PampaiAssistHosting` dopo `DataStartup.usable` e dopo `TranscribeParts`, condividendo `TranscribeParts.registry`, `PampaiResultIndex`, `AvvisiFoto` singleton via Hilt (`AssistConfirmModule` + `PampaiApplication`) e `AiKeyVerifier.refreshIfStale`; `DataStartupWiringTest` resta 100% verde (tutte le nuove dipendenze dietro `dagger.Lazy`).

Nessun dispositivo, nessuna chiave vera, nessun invio di rete reale, nessun push.

### Verifica

| Controllo | Esito |
|---|---|
| Suite completa su `ad3fec9b`, dagli XML freschi (`f27a-t5-rev1-suite`, `--rerun` dopo ciascuno dei tre task, exit 0, 5m 41s) | `app` 212 (26 file), `core-assistant` 1.861 (202 file, **5 saltate** R39.1/R40 in `OspiteFotoTest`), `feature-assistant` 1.006 (125 file) — **3.079 prove totali, 0 rosse, 0 errori, 5 saltate** |
| `lintDebug` su `ad3fec9b`, dagli XML freschi (`f27a-t5-rev1-lint`, exit 0, 3m 03s) | **0 errori, 0 avvisi nuovi nei file toccati**. Totali identici alla tappa 4: `app` 41 avvisi, `core-assistant` 46 avvisi, `feature-assistant` 39 avvisi (i 4 segnalati in `PampaiRoot.kt:186,210,538` e `SettingsRoute.kt:248` sono righe preesistenti non toccate) |
| Revisione indipendente (2º giro, Gemini 4 Neon `xhigh` su `ad3fec9b`) | **REGGE**: tutti i 6 rilievi e tutte e 6 le prove deboli della 1ª revisione chiusi; 0 bloccanti, 0 importanti, 1 nota minore (`store.fingerprint` da spostare dentro `KeyStoreWriteLock.mutex` in `PhotoEditSettings.kt`, inclusa nella Tappa 6) |
| Invarianti (`git diff --check 6c965942..ad3fec9b`, `engine/`, `core-assistant/schemas/`, `DataStartupWiringTest`, `strictToolExecution`) | Puliti e invariati: 0 file toccati in `engine/`, 0 cambi in `core-assistant/schemas/` (Room resta v18), `DataStartupWiringTest` verde, nessun percorso orchestratore alterato |

Non fatti: `assembleProva`, `assembleDebug`, `verificaMetodiDexDebug`, prove su telefono o tablet reali, invii veri (rimandati a Tappa 6 e al collaudo post-R39.1).

### Commit

| Commit | Cosa |
|---|---|
| `478edddf` | Totali costi onesti (`UsageCostTotals`), correzione `ConsumoTool` (N9) in `AriaExtraTools`, query DAO foto (`policies`, `latestPhotoUsage`), helper `ModelliFoto` (`SERVIZI_FOTO`, `eGratuito`, `prezzoIndicativo`), `PhotoEditSettings` PA-22-safe, `AssistRevocationCoordinator.photoWarning`, `TranscribeParts.index` + prova `consumoDiAriaSenzaZeriFalsi` (`ConsumoToolTest`) |
| `e0e210f0` | Collegamento pigro di `OspiteFoto` in `PampaiAssistHosting` (dopo `DataStartup.usable` e `TranscribeParts`), binding singleton `AvvisiFoto`/`PresentatoreFoto` in `AssistConfirmModule`, `AssistHostSource` e `PampaiApplication`, aggiornamento `LavoroFotoTest.capacitaSoloDopoAvvioDati` + prova `treChatSessioneEFotoIndipendenti` (`FotoConcorrenzaTest`) |
| `33d3dd0f` | Aggregazione e formattazione onesta dei costi in `UsageAmounts`, `UsageViewModel` e `UsageRoute` (`IMAGE_EDIT` → «modifica foto», layout impilato a `fontScale >= 1.5f`, chips scorrevoli) + prova `consumiPerAppSenzaZeriFalsi` (`UsageAmountsTest`) |
| `f35517ce` | Pagina `SettingsPage.PHOTO_EDIT` (`PhotoEditModels`, `PhotoNotifications`), collegamento in `SettingsRoute`, `SettingsDirectory`, `AssistantSettingsItems`, `AssistantSettingsViewModel`, `billing_detail` in `strings.xml`, navigazione sicura `"limiti-globali"` → `ProfilePage.UPDATES` in `PampaiRoot` + prove `modelloUnicoSceltoAMano`, `fatturazioneAllaSceltaEAvviso429`, `tettoFotoEStatiDiBlocco` (`PhotoEditSettingsTest`) |
| `10f4cbfc` | Sezione «Modifica delle foto» in `AssistAppsViewModel` e `AssistAppsRoute` (consensi con avviso revoca live, notifiche `ON_RESUME`, tetto giornaliero in `RegoleFoto`, lista sì H4 foto con «Chiedi di nuovo» singolo) + prove `siH4PersistenteSeparatoDaNotes` e `telefonoTabletETestoGrande` (`PhotoEditAppsAndLayoutTest`) |
| `076b3fa1` | Pulizia dispatcher/teardown nelle nuove prove UI (`UsageAmountsTest` senza `Dispatchers.setMain` sotto `createAndroidComposeRule`, `ViewModelStore.clear()` prima di `db.close()` in `PhotoEditSettingsTest`) |
| `8543a967` | Fix della corsa di teardown preesistente in `TakenBackTest` e `EmptyPageTest` (`cancelAndJoin()` su `runtime.scope` prima di `db.close()`) che causava `UncaughtExceptionsBeforeTest` nei test Compose eseguiti sullo stesso worker JVM |
| `0d1ab0b7` | Primo rapporto della Tappa 5 |
| `ad3fec9b` | Chiusura dei 6 rilievi della 1ª revisione (`PhotoNotifications` con `RequestMultiplePermissions` + `rememberSaveable` + sollevamento fuori `LazyColumn`; `PhotoEditSettings` 429 azzerato al cambio chiave e senza falso positivo su cooldown 200 OK + tie-breaker `id DESC` in `latestPhotoUsage`; scrittura atomica `setBillingAndPhotoEditModel` su `viewModelScope` + `NonCancellable`; `glass = false` in `AssistAppsRoute`; dedup frase fatturazione in `PhotoEditModels`; no-op chip già attivo) e rafforzamento di tutte e 6 le prove deboli (+4 prove mirate, tutte viste rosse in `f27a-t5-rev1-red3`) |

### Com'è fatto

| File | Cosa fa |
|---|---|
| `core-assistant/.../usage/UsageCostTotals.kt` | Aggregazione pura condivisa tra pagina Consumi e strumento `consumo` (N9): separa `declaredUsd`/`declaredCount`, `estimatedUsd`/`estimatedCount`, `freeCount`, `unknownCount`, `uncertainCount`; non assimila mai `IGNOTO`/`INCERTO` a 0 né `STIMATO` a dichiarato |
| `core-assistant/.../tools/aria/AriaExtraTools.kt` | `ConsumoTool` (N9): sostituisce `"0 (piani gratuiti o prezzi non noti)"` con totali dichiarati e stimati separati e conteggio esplicito di costi non noti e addebiti da verificare, complessivi e per modello |
| `core-assistant/.../assist/foto/PhotoEditSettings.kt` | Lettura/scrittura Room su `Dispatchers.IO` dietro `DataStartup.usable` (PA-22): osserva limiti globali del Profilo (esclusi `backgroundOnly` e `USER_DAILY_CAP_ID`) e 429 su `foto/gemini/<modello>`, osserva regole giornaliere (`RegoleFoto`) e sì H4 foto filtrati per revisione corrente e `!revoking`, salva `perDay` positivo e revoca il singolo sì H4 confrontando `approvedAtMillis` |
| `core-assistant/.../db/ModificheFoto.kt`, `assist/foto/ModelliFoto.kt`, `assist/AssistRevocationCoordinator.kt`, `assist/transcribe/TranscribeWiring.kt` | Query `policies()` e `latestPhotoUsage(provider, model)` su `ImageEditDao` (zero cambi schema); helper `SERVIZI_FOTO`, `eGratuito`, `prezzoIndicativo` su `ModelliFoto`; `photoWarning(pkg)` su `AssistRevocationCoordinator`; esposizione di `TranscribeParts.index` |
| `core-assistant/.../assist/PampaiAssistHosting.kt`, `app/.../di/AssistConfirmModule.kt`, `app/.../assist/AssistHostSource.kt`, `app/.../PampaiApplication.kt` | Costruzione pigra di `OspiteFoto` dopo `DataStartup.usable` e `TranscribeParts` (tutte le nuove dipendenze dietro `dagger.Lazy` con default `= null`); `AvvisiFoto` singleton condiviso tra `PampaiApplication` e `OspiteFoto` via Hilt (`PresentatoreFoto`) |
| `feature-assistant/.../usage/UsageAmounts.kt`, `UsageViewModel.kt`, `UsageRoute.kt` | Espone `amounts: UsageCostTotals? = null` (compatibile coi costruttori posizionali esistenti), formatta «Speso», per app, per servizio e per modello con etichette oneste per tutte e 5 le origini di costo, traduce `IMAGE_EDIT` in «modifica foto», impila i 3 contatori principali a `fontScale >= 1.5f` e rende scorrevoli i chip periodo |
| `feature-assistant/.../settings/PhotoNotifications.kt`, `PhotoEditModels.kt`, `SettingsRoute.kt`, `SettingsDirectory.kt`, `AssistantSettingsItems.kt`, `AssistantSettingsViewModel.kt`, `PampaiRoot.kt`, `res/values/strings.xml` | Pagina `SettingsPage.PHOTO_EDIT` con componenti Fluid (`FluidListGroup`, `FluidChoiceRow` in `selectableGroup`, `FluidInlineMessage`, `FluidAlert`), scelta manuale unica, dialogo fatturazione Gemini alla scelta, avviso 429, limiti globali con navigazione sicura a `ProfilePage.UPDATES` (`runCatching { getBackStackEntry(Routes.Profile) }.getOrDefault(entry)`), solo gratuiti, notifiche `ON_RESUME` e `billing_detail` aggiornato |
| `feature-assistant/.../assist/AssistAppsViewModel.kt`, `AssistAppsRoute.kt` | Sezione «Modifica delle foto» su Gallery e Keyboard con `ConsentChoiceChips`, avviso revoca live (`NotificheFoto.AVVISO_REVOCA`), banner notifiche `ON_RESUME`, dialogo validato `FluidPromptAlert` per il limite in 24 ore (1..10.000) e lista sì H4 foto con `FluidButton` «Chiedi di nuovo» (`grip = FluidPressGrip.YieldsToScroll`, target >= 48dp, `contentDescription` per TalkBack) |

### Cosa copre ogni prova (8 richieste dal § 9 tappa 5 + aggiornamento `LavoroFotoTest`)

Tutte e 8 le prove richieste dal § 9 tappa 5 sono state viste **rosse prima della protezione reale** (senza cambiare costanti usate dalle prove) e poi **verdi** nella suite completa finale `f27a-t5-suite-finale5`.

| # | Prova (classe) | Cosa copre | Come è stata vista rossa |
|---|---|---|---|
| 1 | `modelloUnicoSceltoAMano` (`PhotoEditSettingsTest`) | Riga «Modifica delle foto» visibile in Modelli → Configurazione anche senza chiavi e trovata dalla ricerca; «Vai a Chiavi e privacy» senza chiavi; nessuna autoselezione con un solo modello disponibile; scelta manuale con costo italiano (`Circa 0,04 USD a modifica`, `Gratuito`, `Prezzo non noto`), persistenza al riavvio (nuovo ViewModel) e nessuna autoselezione se il modello sparisce dal catalogo | Autoselezione sincrona di ripiego sul modello singolo in `PhotoEditModels.kt` → `AssertionError: Failed to assert (Selected = 'false')` (`f27a-t5-red-modello-unico2`, exit 1) |
| 2 | `fatturazioneAllaSceltaEAvviso429` (`PhotoEditSettingsTest`) | `billing_detail` cita trascrizioni lunghe e modifica foto; scelta Gemini con `AiKeyBilling.Unknown` apre «Questa chiave di Gemini ha la fatturazione attiva?» (`Sì`, `No`, `Non lo so`, `Annulla`); `Annulla` non salva; `No` salva `Free`, non salva modello e disabilita con `MOTIVO_FATTURAZIONE`; `Non lo so` salva `BillingAssumed` + modello; 429 in Room su `foto/gemini/<modello>` mostra avviso senza diagnosi automatica + «Vai a Chiavi e privacy» | Bypass del controllo `AiKeyBilling.Unknown` su click Gemini in `PhotoEditModels.kt` (con `freeOnly = false`) → `AssertionError` a `PhotoEditSettingsTest.kt:369` (`f27a-t5-red-fatturazione`, exit 1) |
| 3 | `tettoFotoEStatiDiBlocco` (`PhotoEditSettingsTest`) | «Solo modelli gratuiti» senza opzioni gratuite mostra titolo e avvertenza, non spegne `freeOnly` e conserva `photoEdit`; ignora `backgroundOnly` e `USER_DAILY_CAP_ID`; limite globale del Profilo (anche `end = Long.MAX_VALUE`) mostra banner + «Vai ai limiti globali» e naviga a `Routes.profile(ProfilePage.UPDATES)` senza crash; banner notifiche spente sparisce su `ON_RESUME` dopo grant; persistenza `PhotoEditSettings.setPerDay` | Disattivato ramo `if (state.photoStatus.globalProfileCap)` in `PhotoEditModels.kt` → `AssertionError: TestTag = 'photo-global-cap-banner' is not displayed` (`f27a-t5-red-step4c`, exit 1) |
| 4 | `siH4PersistenteSeparatoDaNotes` (`PhotoEditAppsAndLayoutTest`) | Fluid Keyboard mostra «Modifica delle foto», notifiche spente con `ON_RESUME`, tetto modificabile «Fino a 30 modifiche in 24 ore» (rifiuta `0`, salva `15` in `RegoleFoto`), avviso revoca live (`NotificheFoto.AVVISO_REVOCA`), due sì H4 foto (`foto/openrouter`) con «Chiedi di nuovo» singolo (`approvedAtMillis`) che non tocca gli altri modelli foto né i sì di Notes; pulizia Notes (`TranscribeModelApprovals.clearService` + `modelApprovals.deleteFor`) lascia intatti i sì H4 foto | Disattivato rendering `app.photoApprovals` in `AssistAppsRoute.kt` → `AssertionError: TestTag = 'assist-app-photo-h4-foto/openrouter-vendor/photo-model-a'` non trovato (`f27a-t5-red-step5e`, exit 1) |
| 5 | `consumiPerAppSenzaZeriFalsi` (`UsageAmountsTest`) | End-to-end da Room (`PampaiDatabase` + `UsageRepository` + `UsageViewModel` + `UsageScreen`) su tutte e 5 le origini di costo (`DICHIARATO`, `STIMATO`, `GRATUITO`, `IGNOTO`, `INCERTO`): nessun falso `0 $`/`0,00` con soli ignoti/incerti, «Speso» solo dichiarato (`0,05 $`, mai `0,09 $`), «Stimato 0,04 $», «Gratuito», «Costo non noto», «Addebito da verificare», `IMAGE_EDIT` → «modifica foto», zero foto in `assist_history`, `memories`, `conversations` | Eseguita prima di aggiornare `UsageAmounts`/`UsageViewModel`/`UsageRoute` → `AssertionError: costi non noti/incerti non devono mai apparire come 0 $` (`f27a-t5-red-consumi-ui2`, exit 1) |
| 6 | `treChatSessioneEFotoIndipendenti` (`FotoConcorrenzaTest`) | Tre chat parallele + 4ª in attesa + sessione di sistema + conferma turno sulla chat 1 + canali/ID notifica separati mentre girano modifiche foto Gallery; «Ferma tutto» delle chat (`runtime.cancelAll()`) ferma chat e conferma turno ma lascia viva la conferma foto che completa; condivisione solo di tetto giornaliero AI-06 (2 foto + 2 chat = 4/4 → 3ª foto `LimitReached`) e `usage_events`, 0 righe in `ReplyInbox`, `assist_history`, `conversations`, `memories` | Commentato controllo `SpendCapStatus.Blocked100` in `ModelliFoto.kt` → `AssertionError: il tetto giornaliero AI-06 condiviso ferma la terza modifica expected:<limit_reached> but was:<null>` (`f27a-t5-red-concorrenza3`, exit 1) |
| 7 | `telefonoTabletETestoGrande` (`PhotoEditAppsAndLayoutTest`) | `@GraphicsMode(NATIVE)` sulle 3 schermate della Tappa 5 (`PHOTO_EDIT`, `AssistAppsScreen`, `UsageScreen`): telefono 360dp con testo al 200% in tema scuro e chiaro (target touch >= 48dp, TalkBack `contentDescription`/`hasClickAction`, contatore «Speso» impilato a larghezza piena senza zeri falsi) e tablet 1280dp con colonna di lettura `FluidScreen` contenuta (< 80% larghezza schermo) | Forzato `largeText = false` in `UsageRoute.kt` → `AssertionError: a 200% su 360dp il contatore Speso deve occupare la larghezza piena della card (trovato 171.0 su 720.0)` (`f27a-t5-red-layout`, exit 1) |
| 8 | `consumoDiAriaSenzaZeriFalsi` (`ConsumoToolTest`) | Strumento `consumo` di Aria (N9) su tutte e 5 le origini di costo: mai `"0 (piani gratuiti o prezzi non noti)"`, mai `0 USD` per costi ignoti/incerti, separazione netta tra dichiarato e stimato e conteggio esplicito di costi non noti e addebiti da verificare complessivi e per modello | Eseguita prima della correzione di `ConsumoTool` in `AriaExtraTools.kt` → `AssertionError: mai la vecchia frase fuorviante` (`f27a-t5-red-consumo`, exit 1) |
| + | `capacitaSoloDopoAvvioDati` (`LavoroFotoTest`, aggiornata) | Verifica nel grafo reale di `PampaiAssistHosting` che `assist_image_edit` non sia esposto prima di `DataStartup.usable` e sia esposto subito dopo l'avvio dati restando `ready = false` finché nessun modello è scelto a mano | — (sostituisce `capacitaNonPubblicaNellAppVera` come richiesto da `F27a-tappa5-r39.md` § 4) |

### Fallimenti incontrati

1. **Compilazione `VisionUsageTest.Dao` (`f27a-t5-green-consumo`):** l'aggiunta di un metodo astratto su `UsageEventDao` rompeva lo stub privato `VisionUsageTest.Dao`. Spostata la query `latestPhotoUsage` su `ImageEditDao` in `ModificheFoto.kt` (senza toccare `PampaiDatabase.kt`); build verde (`f27a-t5-green-consumo2`).
2. **Timeout in `FotoConcorrenzaTest` (`f27a-t5-red-concorrenza2`):** `confermaChat1` era stata lanciata su `runtime.scope` senza legarla come figlia di `chat1.second`, quindi `runtime.cancelAll()` cancellava `chat1.second` ma non `confermaChat1`. Passando `chat1.second` nel contesto (`runtime.scope.async(chat1.second)`), `cancelAll()` cancella la conferma di chat e lascia intatta quella foto (`f27a-t5-red-concorrenza3` rossa sull'asserzione AI-06, poi `f27a-t5-green-step2` verde).
3. **Semantica `FluidChoiceRow` e default `freeOnly = true` in `PhotoEditSettingsTest` (`f27a-t5-red-step4c`, `f27a-t5-red-modello-unico`):** (a) `compose.setContent` non può essere invocato più volte nello stesso test → unificato in un solo `setContent` guidato da stato; (b) `FluidChoiceRow` usa `clearAndSetSemantics` esponendo il sottotitolo in `ContentDescription`; (c) `AiSettings().modelStyle.freeOnly` vale `true` di serie → impostato `freeOnly = false` in `setUp()` e rieseguita separatamente la verifica rossa pulita di `fatturazioneAllaSceltaEAvviso429` (`f27a-t5-red-fatturazione`).
4. **Sovrapposizione `Dispatchers.setMain` in `UsageAmountsTest` (`f27a-t5-suite-3moduli`):** `UsageAmountsTest` usava `Dispatchers.setMain(UnconfinedTestDispatcher())` dentro un test con `createAndroidComposeRule`, interferendo con `UsagePerAppTest` sullo stesso worker JVM; inoltre un worker Robolectric ha subito un `EXCEPTION_ACCESS_VIOLATION` JIT in `jvm.dll+0x66d830` (dump `hs_err_pid*`/`replay_pid*` rimossi subito). Rimossa la chiamata a `Dispatchers.setMain` da `UsageAmountsTest` (collezionando `vm.summary` direttamente via `collectAsState()`) e aggiunto `ViewModelStore.clear()` nel `tearDown` di `PhotoEditSettingsTest` (`076b3fa1`).
5. **Corsa di teardown preesistente in `TakenBackTest.kt` / `EmptyPageTest.kt` (`f27a-t5-suite-finale`, `finale2`, `finale3`, `finale4`):** `withRuntime` chiamava `runtime.scope.cancel()` seguito subito da `db.close()` senza attendere la fine di `ChatViewModel.onCleared()` → `engine.dropTemporary()` su `Dispatchers.Default`, facendo lanciare `IllegalStateException` su SQLite chiuso nel test Compose successivo sullo stesso worker (`AriaDrawerTabletTest` / `BranchMarkTest`, `UncaughtExceptionsBeforeTest`). Chiusa in `8543a967` con `withContext(NonCancellable) { runtime.scope.coroutineContext[Job]?.cancelAndJoin() }` prima di `db.close()`; la suite completa successiva (`f27a-t5-suite-finale5`) è passata 3.075/3.075 (0 fallimenti, exit 0).

### Scostamenti dal brief

- **Fix di teardown su `TakenBackTest.kt` ed `EmptyPageTest.kt` (`8543a967`):** i due file di test preesistenti non erano nell'elenco dei file della tappa 5, ma la corsa `runtime.scope.cancel()` vs `db.close()` (già incontrata sporadicamente nella tappa 4) impediva alla suite completa dei 3 moduli di chiudere a 0 fallimenti dopo il nuovo partizionamento dei worker. La modifica è limitata a `cancelAndJoin()` nel solo blocco `finally` di test, senza toccare codice di produzione né asserzioni.
- **`UsageCostTotals` in `:core-assistant`:** l'aggregazione pura dei costi è stata posta in `core-assistant/.../usage/UsageCostTotals.kt` (così sia `ConsumoTool` N9 in `:core-assistant` sia `UsageAmounts`/`UsageViewModel`/`UsageRoute` in `:feature-assistant` condividono la stessa identica logica senza duplicazione).

### Non verificato

- Nessuna esecuzione su telefono o tablet reali: contrasto e resa visiva reale con vetro liquido (`FluidListGroup(glass = true)`) su sfondi chiari/scuri, comportamento reale di TalkBack, prompt di sistema `POST_NOTIFICATIONS` / apertura Impostazioni canale su Android 13–15, e navigazione end-to-end nell'app compilata verso `ProfilePage.UPDATES` con `ProfileViewModel` Hilt reale.
- `assembleDebug`, `assembleProva` e `verificaMetodiDexDebug` non eseguiti (rimandati alla consegna/collaudo tappa 6).
- Prove di integrazione multi-processo con MyCloud Gallery / Fluid Keyboard reali e copione `diProva` (tappa 6).

### Dove attaccare per primi in revisione

1. **Collegamento pigro di `OspiteFoto` in `PampaiAssistHosting.kt` e `PampaiApplication.kt`:** verificare l'ordine di inizializzazione (`DataStartup.usable` → `TranscribeParts` → `OspiteFoto`), che nessuna nuova dipendenza (`photoReceipts`, `photoModels`, `photoSender`, `photoPresenter`, `keyVerifier`) forzi Room sul filo principale all'avvio, e che `AssistConfirmModule` condivida realmente la stessa istanza singleton di `AvvisiFoto` tra `PampaiApplication` e `OspiteFoto` (incluso il caso di avvio a freddo di `ConfermaFotoActivity`).
2. **Stati di blocco e fatturazione Gemini in `PhotoEditModels.kt` + `PhotoEditSettings.kt`:** verificare il caso limite di cambio chiave mentre il dialogo fatturazione è aperto (`billing.set` restituisce `false` → non deve salvare `photoEdit`), il comportamento del banner 429 quando `billing` passa da `BillingAssumed` a `Billing` o quando il modello scelto viene cambiato, e che `readSettingsStatus` ignori esattamente `backgroundOnly = true` e `USER_DAILY_CAP_ID` (ma catturi i limiti globali del Profilo scaduti, futuri o con `end = Long.MAX_VALUE`).
3. **Classificazione legacy e mista in `UsageCostTotals.kt`, `AriaExtraTools.kt` e `UsageAmounts.kt`:** verificare che eventi foto con `costSource = null` e `costUsd = 0.0` vengano classificati `IGNOTO` (mai `GRATUITO`), che eventi non-foto legacy (`CORRECT`, `OPENROUTER`, `GROQ`) conservino il comportamento atteso dalle prove esistenti, e che nessuna combinazione di origini di costo produca un falso `0 $` o sommi stime nel totale dichiarato.
4. **Isolamento H4 foto vs Notes in `PhotoEditSettings.kt`, `AssistAppsViewModel.kt` e `AssistAppsRoute.kt`:** verificare che `revokeApproval` confronti esattamente `approvedAtMillis` e prefisso `foto/`, che `observeAppState` filtri correttamente per `consentRevision` e `!revoking` durante una revoca in corso, e che la revoca del solo permesso foto in `AssistAppsRoute` mostri `NotificheFoto.AVVISO_REVOCA` quando una modifica è viva e lasci intatti tutti gli altri permessi dell'app.
5. **Navigazione `"limiti-globali"` in `PampaiRoot.kt`:** verificare che l'apertura diretta di `Routes.profile(ProfilePage.UPDATES)` dalle Impostazioni (senza `Routes.Profile` sullo stack) istanzi correttamente `ProfileViewModel` sul proprio `entry` e torni pulitamente alla pagina «Modifica delle foto» su Indietro.

---

## Tappa 4 — fogli, avvisi e porte di conferma P-113 (20/12/2026)

Base `aa5822b8`, engine R39 `d5aacc8d` in sola lettura, Room ferma alla v18. Istruzioni: [F27a-tappa4-r39.md](F27a-tappa4-r39.md) e [F27a-brief.md](F27a-brief.md).
Tutta la parte visibile del sì, degli avvisi e della revoca foto è pronta e provata: porta esterna P-113 (`ConfermaFotoActivity`, `confirmUri` attivo), porta interna (`ConfermaFotoInternaActivity`), presentatore reale Android (`AvvisiFoto` + `AvvisiFotoScartoReceiver`), primo consenso foto in `AssistGateActivity` (paragrafo con scelta e costo, banner notifiche, titolo «PampAI di prova» su variante di prova) e revoca in due tempi con avviso in `AssistRevocationCoordinator`.
**Nell'app vera le foto restano spente fino alla tappa 5**: il costruttore `@Inject` di `PampaiAssistHosting` mantiene `photosFactory = null` (`capacitaNonPubblicaNellAppVera` e `DataStartupWiringTest` verdi). Nessun dispositivo, nessuna chiave vera, nessun invio di rete reale.

### Verifica

| Controllo | Esito |
|---|---|
| Suite su `0401a905`, dagli XML freschi (`f27a-t4-rev2-suite`, exit 0, 6m 27s) | `app` 211 (26 file, eseguiti su `0401a905`), `feature-assistant` 997 (122 file, eseguiti su `0401a905`), `core-assistant` 1.859 (200 file, non toccato da `0401a905`, eseguiti `--rerun` su `20fe83b2`) e **5 saltate** (R39.1/R40) — **3.067 prove totali, 0 rosse** |
| `lintDebug` su `0401a905`, dagli XML freschi (`f27a-t4-rev2-lint`, exit 0, 48s) | **0 errori, 0 avvisi nuovi nei file toccati**. Totali invariati rispetto alla tappa 3: `app` 41 avvisi e 1 suggerimento (i 4 su `AndroidManifest.xml` alle righe 38, 43, 44 e 151 erano già presenti), `core-assistant` 46 avvisi, `feature-assistant` 39 avvisi e 2 suggerimenti |
| Revisione indipendente (3º giro, Gemini 4 Neon `xhigh` su `0401a905`) | **REGGE**: tutti i 5 rilievi della seconda revisione chiusi, 0 bloccanti, 0 importanti, 3 note minori |
| Invarianti (`git diff --check aa5822b8..HEAD`, `engine/`, `core-assistant/schemas/`, `PampaiAssistHosting`) | Puliti e invariati: nessuna modifica in `engine/` né negli schemi Room v18; `photosFactory = null` invariato nel costruttore `@Inject` |

Non fatti: `assembleProva`, prove su telefono o tablet, invii veri.

### Commit

| Commit | Cosa |
|---|---|
| `1436a9a0` | `confirmUri` P-113 attivo (`ModificaFotoPampai`), aggancio senza corsa (`ConfermeFoto`), helper condivisi notifiche e testi (`NotificheFoto`), riepilogo consenso su IO (`ModelliFoto`) |
| `82f3bea0` | Revoca foto in due tempi e avviso in `AssistRevocationCoordinator` (`changeImageEditConsent`, `changeAppConsent`, `forgetApp`, `warning`) + 3 prove core e aggiornamento `galleriaPrimoSiPoiOgniSpesa` |
| `c7bd4db4` | Porte `ConfermaFotoActivity` (P-113 `exported="true"`) e `ConfermaFotoInternaActivity` (`exported="false"`), `AvvisiFoto` + `AvvisiFotoScartoReceiver`, `AssistGateActivity` per `NeedsImageEdit`, `AssistHostSource`, `PampaiApplication` e `AndroidManifest.xml` |
| `a29a19dc` | 8 prove di `:app` (`ConfermaFotoTest`), estensione `AssistManifestTest` (`photoConfirmActivitiesAndReceiver` + overlay) e supporto in `AssistTestApp` |
| `ce088869` | Sostituzione `Uri.parse` con `String.toUri()` in `NotificheFoto.kt` per azzerare l'avviso lint `UseKtx` |
| `cf92cbe2` | Rapporto della tappa 4 prima della revisione |
| `acfd24c9` | **Prima revisione:** chiusi tutti gli 8 rilievi (2 bloccanti, 3 importanti, 3 minori) |
| `eb40cfe8` | **Prima revisione:** prove rafforzate sui rilievi e aggiunta `riepilogoConsensoModelliFoto` |
| `20fe83b2` | **Prima revisione:** `AiAssistHost` reale al posto di `spyk` in `revocaDuranteOgniFase` (evita ambiguità sul doppio overload bytecode `setNeedConsent`) |
| `12c31e58` | Rapporto della tappa 4 dopo la prima revisione |
| `0401a905` | **Seconda revisione (chiusa dall'orchestratore):** chiusi tutti i 5 rilievi (4 importanti + 1 minore) e relative prove in `ConfermaFotoTest` |

### Dopo la seconda e terza revisione (**REGGE**)

La seconda revisione su `20fe83b2` non ha trovato più alcun bloccante (5 degli 8 rilievi precedenti chiusi), segnalando 4 casi limite importanti e 1 minore, chiusi in `0401a905`:

| Rilievo | Prima | Adesso | Verifica |
|---|---|---|---|
| **1 · importante** `POST_NOTIFICATIONS` già negato (`USER_FIXED`) richiedeva 3 tocchi | `rifiutatoPrima \|\| giaChiestoPermesso` lasciava due tocchi morti prima delle Impostazioni | In `onRequestPermissionsResult`, con `grantResults.isNotEmpty() && !haPermesso`, `permessoNegatoDefinitivamente = !rationale` (mai salto automatico in callback; su `rationale=true` ritenta il prompt OS, su `rationale=false` il tocco successivo apre subito le Impostazioni) | `consensoUnicoConAvvisiETitoloProva` (copre Indietro, 1° rifiuto `rationale=true`, 2° rifiuto e `USER_FIXED`) |
| **2 · importante** `inAttesaDiNotifiche` e flag persi in rotazione o non azzerati in `onRequestPermissionsResult` | Mancava `onSaveInstanceState` (dopo `forgetExtras()` si perdevano anche i `requested`), e `onRequestPermissionsResult` non azzerava `inAttesaDiNotifiche` | Salvati/ripristinati `inAttesaDiNotifiche`, `permessoNegatoDefinitivamente` e `richiestiSalvati` in `onSaveInstanceState`/`onCreate`; `inAttesaDiNotifiche = false` sempre in `onRequestPermissionsResult` e su fallimento in `attivaNotifiche()` | `consensoUnicoConAvvisiETitoloProva` (rotazione dietro Impostazioni + callback sincrona vuota) |
| **3 · importante** `avviaAggancioLavoro` mostrava dialogo anche con Activity in pausa (`!resumed`) | `aggancia()` chiamava `mostraDialogo()` incondizionatamente anche se un'altra finestra trasparente era sopra | `mostraDialogo()` solo in `onResume()` o in `avviaAggancioLavoro` con `resumed == true` e dopo `finestraVisibile == true`; se `!resumed` libera `reclamate` senza impilare dialoghi | `dueFogliRotazioneEScadenza` (PA in pausa sotto PB trasparente, notifica dopo 80 ms) |
| **4 · importante** rotazione interrotta prima di `onResume` bloccava `finestraAttiva` sul vecchio `idIstanza` | `SessioneTrattenuta` non conservava `idIstanza`, quindi `onStop`/`onDestroy` della nuova istanza non combaciavano col vecchio ID | `SessioneTrattenuta` conserva `idIstanza` e `ripristina()` lo riassegna subito | `dueFogliRotazioneEScadenza` (`ConfermaRotazioneInterrottaActivity` senza `onResume`) |
| **5 · minore** data race su `AvvisiFoto.Voce.istanzaVisibile` | Letto in `pubblicaNotifica` fuori da `lock` senza `@Volatile` | Annotato `@Volatile` | Statico |

La terza revisione indipendente su `0401a905` ha confermato **REGGE** (tutti i 5 rilievi chiusi, 0 bloccanti, 0 importanti; 3 note minori non bloccanti su doppio tocco sincrono in `attivaNotifiche()`, `avvisi == null` su Activity già in chiusura e `liberaFinestra` anticipato fra `onCreate` e il primo `onResume`). **Tappa 4 chiusa.**

### Dopo la prima revisione

La prima revisione su `cf92cbe2` ha dato **non regge** con 2 bloccanti, 3 importanti, 3 minori e 7 prove da rafforzare. Tutti verificati sul codice e chiusi:

| Rilievo | Prima | Adesso | Prova caduta senza la correzione |
|---|---|---|---|
| **1 · bloccante** `AssistGateActivity` con `android:noHistory="true"` | Aprendo le Impostazioni notifiche Android chiudeva subito il foglio su `onStop` consegnando `RESULT_CANCELED`; `onResume()` non girava mai | Rimosso `android:noHistory="true"` dal manifest; `inAttesaDiNotifiche` (impostato aprendo prompt/Impostazioni, azzerato in `onResume`) e chiusura `RESULT_CANCELED` in `onStop()` se `!isChangingConfigurations && !inAttesaDiNotifiche && !deciding` | `AssistManifestTest.gateActivityIsNotSingleTask` (`expected:<0> but was:<128>`), `consensoUnicoConAvvisiETitoloProva` (`non muore sul prompt POST_NOTIFICATIONS`) |
| **2a · bloccante** `AvvisiFoto` senza ID di istanza (`Act1.pause → Act2.resume → Act1.stop` sullo stesso gettone) | `Act1.onStop` chiamava `finestraNascosta(gettone)` e metteva `visibile = false` / ripubblicava la notifica mentre `Act2` era visibile; scartarla annullava `Act2` | `istanzaId` univoco su ogni `ConfermaFotoBaseActivity`; `AvvisiFoto` traccia `FinestraAttiva(gettone, istanzaId, chiudiSilenziosamente)` e `voce.istanzaVisibile`; `finestraVisibile` trasferisce il possesso e chiude silenziosamente `Act1`; `finestraNascosta(gettone, istanzaId)` agisce solo se `voce.istanzaVisibile == istanzaId`; `setAutoCancel(true)` sulla notifica | `homeRiproponeLaNotifica` (`Act1 chiusa silenziosamente`) |
| **2b · bloccante** due finestre trasparenti sovrapposte (A e B) | Con `windowIsTranslucent`, aprire B mentre A era aperta lasciava due dialoghi impilati | `finestraVisibile(gettoneB, idB)` chiude silenziosamente A (senza rispondere `false`) e ripubblica la notifica di A (se ancora in attesa e notifiche attive): strettamente **una finestra alla volta** | `dueFogliRotazioneEScadenza` (`A chiusa silenziosamente all'apertura di B`) |
| **3 · importante** corsa `ConfermeFoto.chiedi` vs `chiudiPerApp` | `chiudiPerApp` tra inserimento in `attese` e `mostra` (o durante `mostra`) consumava `ritirata` prima della fine di `mostra`, lasciando `Voce` e timer da 400 ms orfani | Stato sincronizzato per singola `Attesa` (`chiusa`, `inMostra`, `mostrata`, `ritirata`): se già chiusa prima di `mostra` non chiama `mostra`; se `chiudiPerApp` arriva *durante* `mostra`, il `finally` di `mostra` garantisce `ritira` dopo `mostra` | `revocaDuranteOgniFase` (`nessuna mostra ne' ritiro se gia' chiusa prima di mostra expected:<[]> but was:<[ritira, mostra]>`) |
| **4 · importante** corsa `AvvisiFoto.finestraVisibile` dopo `ritira` | Se `ritira` girava fra `inAttesa` e `finestraVisibile`, `finestraAttiva` restava bloccata sul gettone morto | Dentro `synchronized(lock)`, `finestraVisibile` controlla subito `if (conferme()?.inAttesa(gettone) == null) return false` senza toccare `finestraAttiva` né `visibiliPrima`; `ConfermaFotoBaseActivity` chiama `chiudi()` se torna `false` | `dueFogliRotazioneEScadenza` (`gettone chiuso rifiutato da finestraVisibile`) |
| **5 · importante** `onRequestPermissionsResult` apriva subito le Impostazioni su Indietro | Indietro / `grantResults` vuoto lasciava `rationale = false` e apriva di colpo le Impostazioni | `onRequestPermissionsResult` non apre mai le Impostazioni: aggiorna solo il banner e imposta `permessoNegatoDefinitivamente = true` solo su rifiuto esplicito (`grantResults.isNotEmpty() && !haPermesso`) senza rationale dopo un rifiuto precedente (`rifiutatoPrima || giaChiestoPermesso`), così sarà solo il tocco successivo su «Attiva le notifiche» ad aprire le Impostazioni | `consensoUnicoConAvvisiETitoloProva` (`Indietro sul primo prompt non apre Impostazioni expected null, but was:<Intent { act=android.settings.APP_NOTIFICATION_SETTINGS }>`) |
| **6 · minore** `ConfermaFotoBaseActivity.onStop()` durante `attesaLavoro` | Liberava la finestra ma lasciava viva `scope` di `attendiPerLavoro`, rischiando un dialogo su Activity in background | Su `!isChangingConfigurations && attesaLavoro != null` azzera `attesaLavoro`, cancella `scope` e chiama `finish()` | `homeRiproponeLaNotifica` (`Home durante attesaLavoro chiude subito`) |
| **7 · minore** `AssistRevocationCoordinator` silenziava eccezioni di `photoParts(pkg)` | `runCatching { photoParts(pkg) }.getOrNull()` in `changeImageEditConsent` e `changeAppConsent` inghiottiva l'errore | Registra il fallimento in `cleanup` con `.onFailure { cleanup += it }` (come già `forgetApp`), propagandolo via `ConsentCleanupException` o suppressed | `revocaDuranteOgniFase` (`eccezione photoParts segnalata in changeImageEditConsent: null`) |
| **8 · minore** `ConfermeFoto.attendiPerLavoro` | `launch` senza `CoroutineStart.UNDISPATCHED` poteva sottoscrivere `stato`/`chiusure` dopo il ricontrollo sincrono su dispatcher non-`immediate` | `osservaArrivo` e `osservaChiusura` avviati con `launch(start = CoroutineStart.UNDISPATCHED)` | — (garanzia strutturale su dispatcher arbitrari) |

### Com'è fatto

| File | Cosa fa |
|---|---|
| `core-assistant/.../assist/foto/NotificheFoto.kt` | Stato completo notifiche (`POST_NOTIFICATIONS` API 33+, `areNotificationsEnabled()`, canale `pampai_assist_photo_confirm` != `IMPORTANCE_NONE`), creazione canale privato ad alta importanza, intent permesso/impostazioni, formattazione USD italiana e testi esatti di consenso, conferma e avviso revoca (condivisi tra `:app` e tappa 5 `:feature-assistant`) |
| `core-assistant/.../assist/foto/ConfermeFoto.kt` | Espone `attive: StateFlow<Map<String, DomandaFoto>>`, `sfondo`, aggancio senza corsa `inAttesaPerLavoro`/`attendiPerLavoro` (con `CoroutineStart.UNDISPATCHED`), prenotazione finestra `reclamaFinestra`/`liberaFinestra`/`eReclamata`, `rifiutaLavoro` e `chiudiPerApp` (stato `chiusa`/`inMostra`/`mostrata`/`ritirata` sincronizzato per singola `Attesa`) |
| `core-assistant/.../assist/foto/ModelliFoto.kt` | `riepilogoConsenso()` su `Dispatchers.IO` per mostrare nel primo consenso solo la scelta reale del modello (o l'assenza di modello scelto) |
| `core-assistant/.../assist/foto/ModificaFotoPampai.kt` | Restituisce `AiAssistImageEdit.newConfirmUri()` in `confirmUri`, usa `NotificheFoto.eTastiera` in `capabilities` e chiama `conferme.rifiutaLavoro` se `confirm` rifiuta subito |
| `core-assistant/.../assist/foto/OspiteFoto.kt` | Aggiunge `haModificaViva(app)` (controlla `conferme.attive` + `host.receipts.all()`) e `verificaEFinisciRevoca(ospite, app, bisogni, revisione)` su `FotoParts` |
| `core-assistant/.../assist/AssistRevocationCoordinator.kt` | Collega `photos = { hosting.photos }`, aggiunge `changeImageEditConsent`, integra la revoca foto in 5 passi in `changeAppConsent` e `forgetApp` (`cominciaRevoca` → chiusura conferme → revoca ospite + `revokeNeed` → verifica `salvaConsensi()` + rilettura consenso + assenza `KindEdit` nell'indice → `finisciRevoca`, senza silenziare eccezioni di `photoParts`), e aggiorna `warning(pkg)` |
| `app/.../assist/AvvisiFoto.kt` | `PresentatoreFoto` reale Android: una finestra alla volta tracciata per `(gettone, istanzaId)` con chiusura silenziosa della precedente, controllo `inAttesa` in `finestraVisibile`, timer di ripiego 400 ms, notifica privata `autoCancel` «Aria aspetta il tuo sì» (pubblica a schermo bloccato solo «Apri PampAI», zero tasti d'azione, `PendingIntent` col solo gettone casuale monouso), `AvvisiFotoScartoReceiver` non esportato, percorso diretto P-113 consentito per Gallery in primo piano a notifiche spente e chiusura rapida `false` (`spent=false`) per Keyboard/secondo piano/non-diretto |
| `app/.../assist/ConfermaFotoActivity.kt` | Base comune con `istanzaId` univoco + porta esterna P-113 (`ConfermaFotoActivity`, `exported="true"`, non `singleTask`, verifica `callerOf` + `claimConfirmation`, ignora qualsiasi extra interno) e porta interna (`ConfermaFotoInternaActivity`, `exported="false"`, solo gettone). Rotazione trattenuta con `onRetainNonConfigurationInstance`, Home (`onStop`) ripropone la notifica senza rispondere `false` e chiude subito se ancora in `attesaLavoro`, `filterTouchesWhenObscured = true`, `setCanceledOnTouchOutside(false)`, chiusura automatica da `ConfermeFoto.attive` |
| `app/.../assist/AssistGateActivity.kt` | Gestisce `NeedsImageEdit` (attende `consentHost()`, legge `photoConsentSummary()` su `Dispatchers.IO`), conserva `step.question` intera e aggiunge il solo paragrafo PampAI, titolo «PampAI di prova» su variante di prova per i soli consensi foto, banner notifiche con «Attiva le notifiche» ricontrollato in `onResume`, senza `noHistory` (sopravvive all'apertura prompt/Impostazioni notifiche tramite `inAttesaDiNotifiche`, chiude `RESULT_CANCELED` su `onStop` normale), `onRequestPermissionsResult` senza salti automatici alle Impostazioni |
| `app/.../AssistHostSource.kt`, `PampaiApplication.kt`, `AndroidManifest.xml` | Espongono host foto, conferme, avvisi e riepilogo consenso su IO senza aprire Room sul filo principale (`photoEditHost`/`photoConfirmations` non inizializzano `assistHostingLazy` a freddo); registrano le due porte e il ricevitore scarto nel manifest e rimuovono `noHistory` da `AssistGateActivity` |

### Cosa copre ogni prova (11 richieste + manifest + `riepilogoConsenso` + aggiornamento tappa 3)

Tutte e 11 le prove richieste dal § 9 tappa 4, più `riepilogoConsensoModelliFoto` e `gateActivityIsNotSingleTask`, sono state viste **rosse prima della protezione reale** (spegnendo la protezione nel codice di produzione, senza alterare le costanti delle prove) e poi **verdi** sul codice finale `20fe83b2`.

| # | Prova (classe) | Cosa copre | Come è stata vista rossa |
|---|---|---|---|
| 1 | `consensoUnicoConAvvisiETitoloProva` (`ConfermaFotoTest`) | Un solo consenso `NeedsImageEdit` per Gallery e Keyboard: `step.question` intera (inclusi avvisi tastiera), unico paragrafo PampAI con modello e costo italiano (`0,04 USD` / nessun modello), titolo «PampAI di prova» solo su variante di prova e **solo** su consensi foto (consenso non-foto invariato), `onRequestPermissionsResult` (Indietro/`grantResults` vuoto e 1°/2° rifiuto non aprono Impostazioni in callback; tocco successivo sì), `onStop` sopravvive aprendo prompt/Impostazioni notifiche e rientra in `onResume`, `onStop` normale chiude `RESULT_CANCELED`, `filterTouchesWhenObscured` | Ramo `chiedeFoto` spento (`f27a-t4-app-red1`), `inAttesaDiNotifiche` tolto (`f27a-t4-rev1-redA`: `non muore sul prompt POST_NOTIFICATIONS`), vecchio salto Impostazioni in `onRequestPermissionsResult` (`f27a-t4-rev1-redB`: `Indietro sul primo prompt non apre Impostazioni`) |
| 2 | `notificheSpentePrimaDelTocco` (`ConfermaFotoTest`) | Notifiche/canale spenti prima del tocco: Gallery gratuita fidata parte senza blocchi; Gallery a pagamento in primo piano resta consentita via P-113; Keyboard o richiesta in secondo piano chiudono subito con `cancelled` e `spent=false` senza attendere 120 s; con `raggiungibile() == false` `capabilities` risponde `not_ready` + `MOTIVO_AVVISI` | Spento controllo `canaleSpento` in `NotificheFoto.stato` → `AssertionError` a `ConfermaFotoTest.kt:496` (`f27a-t4-app-red1`) |
| 3 | `homeRiproponeLaNotifica` (`ConfermaFotoTest`) | `setCanceledOnTouchOutside(false)`, Home / cambio app (`onStop` con `!isChangingConfigurations`): non risponde `false`, ripropone la notifica privata `FLAG_AUTO_CANCEL` («Aria aspetta il tuo sì», pubblica «Apri PampAI», zero tasti d'azione, solo gettone nel `PendingIntent`), ordine reale Android `Act1.pause → Act2.resume → Act1.stop` sullo stesso gettone senza notifiche spurie né annullamento di `Act2` allo scarto, scarto senza finestra chiude `false`, e Home durante `attesaLavoro` chiude subito l'Activity senza mostrare dialoghi in background | Rimosso `avvisi?.finestraNascosta` (`f27a-t4-app-red1`), rimossa chiusura istanza precedente (`f27a-t4-rev1-redA`: `Act1 chiusa silenziosamente`), tolto `finish()` su `attesaLavoro` in `onStop` (`f27a-t4-rev1-redB`: `Home durante attesaLavoro chiude subito`) |
| 4 | `dueFogliRotazioneEScadenza` (`ConfermaFotoTest`) | Corsa R39 `claimConfirmation` prima di `chiedi`, rotazione durante `attesaLavoro` e con dialogo aperto (senza rispondere `false` né richiamare `claimConfirmation`), apertura di B **mentre A è ancora aperta** (chiude A silenziosamente senza `false`, ripropone notifica A, strettamente una finestra alla volta), scadenza reale da `confirmMillis`, chiusura automatica a revoca/scadenza e `finestraVisibile` su gettone già chiuso che non blocca `finestraAttiva` | `onRetainNonConfigurationInstance()` reso `null` (`f27a-t4-app-red1`), tolta `daChiuderePrecedente` (`f27a-t4-rev1-redA`: `A chiusa silenziosamente all'apertura di B`), tolto controllo `inAttesa` in `finestraVisibile` (`f27a-t4-rev1-redB`: `gettone chiuso rifiutato da finestraVisibile`) |
| 5 | `indirizzoVecchioRifiutato` (`ConfermaFotoTest`) | URI scaduto sullo **stesso** `BancoFoto` / `AiAssistImageEditHost` che lo ha emesso (plus malformati/inesistenti): chiuso subito senza mostrare dialogo e senza disturbare la richiesta 2 legittima sullo stesso host | Bypassato `claimConfirmation` in `ConfermaFotoActivity` → `AssertionError: URI rifiutato: pampai://image-edit/confirm/...` (`f27a-t4-app-red2`) |
| 6 | `indirizzoGiaUsatoRifiutato` (`ConfermaFotoTest`) | Replay dello stesso `confirmUri` già reclamato: chiuso subito senza mostrare dialogo né interferire con la sessione legittima | Stesso bypass di `claimConfirmation` → `AssertionError: replay dello stesso URI chiuso subito` (`f27a-t4-app-red2`) |
| 7 | `indirizzoDiAltraAppRifiutato` (`ConfermaFotoTest`) | Chiamante diverso (es. Keyboard sull'URI di Gallery) o chiamante assente/non in policy, più extra/gettoni interni e `PoisonedViewIntent`: chiuso subito senza consumare l'URI legittimo, che Gallery riesce poi a reclamare | Stesso bypass di `claimConfirmation` → `AssertionError: intruso dev.pampa.keyboard chiuso subito` (`f27a-t4-app-red2`) |
| 8 | `aprireNonAutorizzaLaSpesa` (`ConfermaFotoTest`) | Aprire `ConfermaFotoActivity` (via `AiAssistClient.openImageEditConfirmation`) o `ConfermaFotoInternaActivity`, ruotare, Home e distruggere: **0 invii** finché non arriva un tocco esplicito su «Modifica»; `filterTouchesWhenObscured = true`, `setCanceledOnTouchOutside(false)`, «Annulla» e **Indietro (`onBackPressed`)** chiudono `cancelled` con `spent = false`; corsa revoca durante `AvvisiFoto.mostra()` lascia 0 notifiche orfane | Inserito temporaneamente `gestore.rispondi(trovata.gettone, true)` in `ConfermaFotoBaseActivity.aggancia` → `AssertionError: aprire P-113 non autorizza expected:<0> but was:<1>` (`f27a-t4-app-red3`) |
| 9 | `rafficaEOrigineChiedonoIlSi` (`OspiteFotoTest`) | Keyboard con modello noto a pagamento: 3 richieste in 5 minuti partono senza foglio, la 4ª (raffica) e una richiesta in secondo piano (`origin = Background`) chiedono conferma con `sfondo` propagato in `DomandaFoto` | Forzato `sfondo = false` in `ModificaFotoPampai.confirm` → `AssertionError: flag sfondo propagato a DomandaFoto` (`f27a-t4-core-red`) |
| 10 | `siPuntualeNonSalvaH4` (`OspiteFotoTest`) | Keyboard con modello `unknown`: un sì puntuale su `untrusted`, `Background` o raffica mostra il foglio puntuale («Modifica») e **non** salva l'approvazione H4 permanente; la richiesta normale successiva mostra il foglio H4 («Consenti per questo modello») e solo dopo quella le richieste normali partono senza chiedere | Cambiato `perSempre` in `scelta.prezzoUsd == null` → `AssertionError: secondo piano non e' H4` (`f27a-t4-core-red`) |
| 11 | `revocaDuranteOgniFase` (`OspiteFotoTest`) | Revoca foto tramite `AssistRevocationCoordinator` (`changeImageEditConsent`, `changeAppConsent`, `forgetApp`) in ogni fase (receiving, confirming, queued, scheduled, editing, done), `warning(pkg)` solo foto e combinato (trascrizione + foto), verifica su dati reali che revocare solo le foto lascia intatti app, pagina, file, trascrizione, cronologia (`assist_history`) e ricordi (`MemoryRepository`), fallimento persistenza P-127 (`ConsentCleanupException` con `revoking = 1`), fallimento salvataggio consenso (`ConsentNotSavedException` preservata con `revoking = 1` su `AiAssistHost` reale), eccezione `photoParts` non silenziata in `changeImageEditConsent`/`changeAppConsent` e corsa deterministica `ConfermeFoto.chiedi` vs `chiudiPerApp` (prima e durante `mostra`) | `photoParts` reso `null` (`f27a-t4-core-red`), tolta guardia `chiusa`/`inMostra` in `ConfermeFoto` (`f27a-t4-rev1-redA`: `expected:<[]> but was:<[ritira, mostra]>`), tolto `.onFailure { cleanup += it }` (`f27a-t4-rev1-redB`: `eccezione photoParts segnalata: null`) |
| + | `riepilogoConsensoModelliFoto` (`OspiteFotoTest`) | Verifica diretta di `ModelliFoto.riepilogoConsenso()` su pagato con virgola (`0,04 USD`), gratuito, prezzo ignoto e nessun modello scelto (`null`, senza segnaposto) | `riepilogoConsenso()` reso `null` (`f27a-t4-rev1-redA`) |
| + | `gateActivityIsNotSingleTask` & `photoConfirmActivitiesAndReceiver` (`AssistManifestTest`) | Verifica manifest: `AssistGateActivity` esportata, `excludeFromRecents`, non `singleTask`/`singleInstance` e **senza `FLAG_NO_HISTORY`**; `ConfermaFotoActivity` (`exported=true`, non `singleTask`/`singleInstance`, `excludeFromRecents`, `noHistory`, `taskAffinity=""`, `ACTION_VIEW` su `pampai://image-edit/confirm/`), `ConfermaFotoInternaActivity` (`exported=false`), `AvvisiFotoScartoReceiver` (`exported=false`) e overlay `debug`/`diProva` puliti | Rimesso `android:noHistory="true"` su `AssistGateActivity` (`f27a-t4-rev1-redB`: `expected:<0> but was:<128>`) |
| + | `galleriaPrimoSiPoiOgniSpesa` (`OspiteFotoTest`, aggiornata) | Verifica che `confirmUri` sia presente in `TYPE_CONFIRM` e nello `status` durante l'attesa e sparisca appena reclamato o chiuso (invece di `null` come nella tappa 3) | — (aggiornamento richiesto da `F27a-tappa4-r39.md` § 1) |

### Fallimenti incontrati

1. **Compilazione `:core-assistant` (`f27a-t4-core-unit`):** `AiAssistImageEditHost.inFlight` è `internal` in `engine-ai-bridge` e mancavano gli import `launch`/`coroutineScope` in `ConfermeFoto.kt`. Risolto calcolando `haModificaViva` da `conferme.attive` + `host.receipts.all()` e aggiungendo gli import.
2. **Clash firma costruttori (`f27a-t4-core-unit2`):** sovrapposizione JVM tra `private constructor(PresentatoreFoto, PianiFoto?)` e `internal constructor(PresentatoreFoto, PianiFoto)` in `ConfermeFoto.kt`. Unificati in un solo costruttore `internal` con default `piani: PianiFoto? = null` + costruttore pubblico.
3. **Timeout in `revocaDuranteOgniFase` (`f27a-t4-core-unit3`):** `CountDownLatch.await` bloccava lo `StandardTestDispatcher` del banco (`OspiteKit`). Sostituito con `finche(...)` che avanza lo scheduler.
4. **Tetto 6/min raggiunto in `revocaDuranteOgniFase` (`f27a-t4-core-new`):** il 6° invio di Gallery nello stesso minuto virtuale toccava legittimamente il limite `limit_reached`. Avanzato l'orologio virtuale di 60 s prima della fase finale (`f27a-t4-core-new2` verde 4/4).
5. **Prima compilazione `ConfermaFotoTest.kt` (`f27a-t4-app-unit`):** costruttori/costanti `internal` non visibili da `:app`; passato al costruttore pubblico `AiAssistClient(app, config)` con `ShadowContentResolver.registerProviderInternal` e a `NotificheFoto.AVVISO_NOTIFICHE`.
6. **Fallimenti sporadici preesistenti in `:feature-assistant` (`f27a-t4-suite-rerun` e `f27a-t4-rev1-suite-rerun`):** `EmptyPageTest.leavingTemporaryDropsQueuedDraft` (prima corsa) e `EmptyPageTest.reentryFromIcon` (dopo la prima revisione) hanno fallito una volta ciascuno con `IllegalStateException` su `SQLiteDatabase: :memory:` / `SQLiteConnectionPool` durante il teardown del DB in-memory (file mai toccato nella tappa 4). Verdi nella suite finale completa (`f27a-t4-rev1-suite-rerun2`, 997/997).
7. **`--rerun` di Gradle passato una volta sola (`f27a-t4-suite-rerun2`):** in Gradle `--rerun` si applica al solo task immediatamente precedente. Nelle corse finali `--rerun` è stato passato dopo ciascuno dei tre task, eseguendo tutti e tre i moduli da capo in un'unica corsa verde.
8. **Avviso lint `UseKtx` (`f27a-t4-lint`):** `NotificheFoto.kt:123` usava `Uri.parse(...)` portando `core-assistant` a 47 avvisi. Corretto in `ce088869` con `"package:${context.packageName}".toUri()`; lint tornato a 46 avvisi (0 nuovi nei file toccati).
9. **Prima revisione — `spyk(nuova.host)` su `AiAssistHost` (`f27a-t4-rev1-suite-rerun`):** `AiAssistHost` espone due overload bytecode con lo stesso nome JVM `setNeedConsent` (`AiAssistChoiceOutcome` vs `void` deprecato, `AiAssistHost.kt:418,443`); nella suite completa `spyk` poteva non intercettare la chiamata. Sostituito in `20fe83b2` con un `AiAssistHost` reale + `AiAssistConsentStore` che restituisce `supportsNeed = false` (`AiAssistChoiceOutcome.Unsupported` → `ConsentNotSavedException`), 100% deterministico.
10. **Prima revisione — ciclo Robolectric in `ConfermaFotoTest` (`f27a-t4-rev1-unit` / `unit2` / `app-ok`):** (a) `Activity.requestPermissions` accoda `ACTION_REQUEST_PERMISSIONS` in `nextStartedActivity` e lascia `mHasCurrentPermissionsRequest = true` finché il framework non chiama `dispatchRequestPermissionsResult`; (b) dopo `stop()` in Robolectric SDK 35 serve `restart().resume()` per azzerare `mStopped` prima di un secondo `stop()`. Sistemati nella prova.

### Scostamenti dal brief e osservazioni sull'engine R39

- **Corsa reale R39 P-113 (`engine/engine-ai-bridge/.../AiAssistImageEditHost.kt:497-516`):** il ponte emette `TYPE_CONFIRM` con `confirmUri` e abilita `claimConfirmation` prima di invocare `editor.confirm(request)`. Non essendo toccabile `engine/`, `ConfermeFoto` gestisce l'aggancio per `(app, opId)` con `attendiPerLavoro` + `reclamaFinestra`, così `ConfermaFotoActivity` non apre una seconda Activity né fallisce se il chiamante arriva prima che `chiedi(...)` inserisca `DomandaFoto`.
- **`AiAssistImageEditHost.inFlight` è `internal` (`AiAssistImageEditHost.kt`):** `FotoParts.haModificaViva(app)` verifica quindi `conferme.attive.value` (modifiche in attesa di sì) e `host.receipts.all()` (`!finished`, modifiche accettate/in corso) senza dipendere da membri interni dell'engine.
- **P-127 (`engine/engine-ai-bridge/.../AiAssistConsent.kt:177`):** la persistenza con `apply()` è mitigata lato `AssistRevocationCoordinator` chiamando `salvaConsensi()` (commit sincrono su disco) e verificando rilettura del consenso + assenza di voci `KindEdit` nell'indice prima di chiamare `regole.finisciRevoca`.
- **`NotificheFoto` collocato in `:core-assistant`:** anziché duplicare helper tra `:app` e `:feature-assistant` (che ne avrà bisogno nella tappa 5 per le impostazioni), stato notifiche, intent di sistema e testi esatti vivono in `core-assistant/.../assist/foto/NotificheFoto.kt` e `AvvisiFoto` li riespone come facciata per `:app`.
- **Nessuna sveglia a freddo di Hilt/Room dalla porta esportata:** in `PampaiApplication`, `photoEditHost()` e `photoConfirmations()` restituiscono `null` se `assistHostingLazy` non è ancora inizializzato; se un'app chiama `ConfermaFotoActivity` con un URI vecchio a processo freddo, la finestra si chiude subito senza aprire Room.

### Non verificato

- Nessuna esecuzione su telefono o tablet reali: restrizioni BAL di Android 14/15 sull'apertura di `ConfermaFotoInternaActivity` da sfondo, vero prompt di sistema `POST_NOTIFICATIONS`, resa reale di `publicVersion` («Apri PampAI») a schermo bloccato, vero overlay contro `filterTouchesWhenObscured`, TalkBack e contrasto/dimensionamento del dialogo con testi lunghi.
- Verifica reale della firma del chiamante tra due processi Android distinti (Gallery/Keyboard reali contro PampAI reale): in Robolectric `callerOf` e `openImageEditConfirmation` girano nello stesso processo con `ShadowContentResolver` e `callingPackage` impostato dal banco.
- `assembleProva` / `assembleDebug` APK e collegamento di `photosFactory` nell'app vera (rimandato per vincolo alla tappa 5).

### Dove attaccare per primi in revisione

1. **Corsa P-113 in `ConfermaFotoBaseActivity.avviaAggancioLavoro` + `ConfermeFoto.attendiPerLavoro` (`ConfermaFotoActivity.kt`, `ConfermeFoto.kt`):** verificare cosa succede se l'utente preme Home o ruota lo schermo nella breve finestra fra `claimConfirmation` e l'arrivo di `DomandaFoto`, o se il lavoro viene annullato/revocato esattamente in quel millisecondo (timeout, rilascio di `reclamaFinestra`, nessuna finestra orfana).
2. **Interazione `noHistory="true"` + `onStop` + `onDestroy` + rotazione (`ConfermaFotoActivity.kt`, `AvvisiFoto.kt`):** verificare che l'uscita con Home riproponga la notifica senza mai inviare `false`, che la rotazione non liberi `attesaLavoro` né richiami `claimConfirmation`, e che `AvvisiFotoScartoReceiver` non chiuda mai una domanda mentre una nuova finestra la sta mostrando (`visibile == true`).
3. **Notifiche spente e percorso diretto P-113 (`AvvisiFoto.mostra` / `alTermineAttesa`, `ModificaFotoPampai.capabilities`):** verificare che nessuna combinazione di Gallery in secondo piano, Keyboard o apertura bloccata resti appesa per 120 s quando le notifiche sono spente, e che al contrario Gallery in primo piano via P-113 resti apribile a notifiche spente.
4. **Ordine dei 5 passi di revoca in `AssistRevocationCoordinator` (`changeImageEditConsent`, `changeAppConsent`, `forgetApp`):** verificare che un fallimento di `salvaConsensi()`, `revokeNeed` o persistenza del consenso lasci sempre `revoking = 1` in Room senza nascondere l'eccezione principale della scelta (`ConsentNotSavedException` / `ConsentCleanupException` / `RevocationPartialException`).
5. **Consenso foto in `AssistGateActivity`:** verificare che `photoConsentSummary()` non tocchi mai Room sul filo principale, che `onResume` / `onRequestPermissionsResult` gestiscano correttamente il rifiuto definitivo di `POST_NOTIFICATIONS` (senza loop di apertura impostazioni), e che i consensi non-foto non siano alterati (incluso il titolo su variante di prova).

---

## Tappa 3 — l'ospite vero sul banco (20/12/2026)

Base `39f52ecb`, engine R39 `d5aacc8d` in sola lettura, Room ferma alla v18. Istruzioni: [F27a-tappa3-r39.md](F27a-tappa3-r39.md).
Il percorso è completo sul banco: richiesta di un'app → sì → un solo invio → conto → copia → recupero. **Nell'app vera non è collegato niente**:
nessuna capacità nuova, nessun tasto, `confirmUri` resta `null`. Nessun invio vero, nessuna spesa, nessuna chiave, nessun dispositivo.

**Prima della R39.1 non si pubblica e non si collauda sul tablet.** Cinque prove sono scritte e saltate, ognuna con la versione che la accende.

### Verifica

| Controllo | Esito |
|---|---|
| Suite su `fbe64be1`, dagli XML, con `--rerun` | `app` 202, `core-assistant` 1.855 e 5 saltate, `feature-assistant` 997: **0 rosse** |
| `lintDebug` su `fbe64be1`, dagli XML | 0 errori, nessun avviso nei file delle foto. Avvisi: `app` 41 e 1 suggerimento, `core-assistant` 46, `feature-assistant` 39 e 2 suggerimenti |
| `git diff --check`, `engine`, schemi di Room, manifest | Puliti e invariati |

Non fatti: `assembleProva`, prove su telefono o tablet, invii veri.

### Commit

| Commit | Cosa |
|---|---|
| `bda59bb9` | I sì della trascrizione non toccano quelli delle foto (revoca, riconciliazione, elenco di Notes) |
| `9491fb30` | Proporzioni e lato lungo di `gemini-3.1-flash-lite-image`, letti nei documenti |
| `94a1d9c9` | Ricevute: le tre scritture nuove della R39, e lo zero che vale solo per il modello partito davvero (N2) |
| `73cf9ecd`, `4aa5f131` | L'ospite delle foto, il banco e le prove |
| `7ade44a3` | Prova per l'engine: uno scarto con l'indice illeggibile |
| `3f4e68b0` | **Revisione, 1 e 2:** revoca e annullamento lasciano un segno che resta |
| `6c4c6aac` | **Revisione, 3:** il sì permanente si scrive solo quando il ponte l'ha ricevuto |
| `9aa3cc23` | **Revisione, 4:** un lavoro chiesto con un altro archivio non parte |
| `77dccd7b` | Prove della revisione |
| `86b19f96` | Un avviso del lint: chi salva i consensi dice se ci è riuscito |
| `ef6f6c15` | Il rapporto dopo la prima revisione |
| `fd12e1b9` | Del coordinatore: la prova della dettatura aspetta lo stato, e le prove di `core-assistant` hanno 1 GB |
| `fbe64be1` | **Seconda revisione:** i cinque rilievi e le loro prove |

### Dopo la prima revisione

La revisione su `1c4fb9bc` ha detto **non regge**. Ho riletto ogni rilievo sul codice: erano tutti veri.

| Rilievo | Prima | Adesso | Prova caduta senza la correzione |
|---|---|---|---|
| **1 · bloccante** una revoca finita lasciava tornare una foto | Il rilascio era solo nella lettura e spariva a fine revoca. Una copia in ritardo tornava consegnabile con un sì nuovo | `cominciaRevoca` rilascia nella stessa transazione tutte le ricevute concluse dell'app. Quelle che si chiudono mentre dura nascono rilasciate. La spesa resta | `revocaFinitaNonRiapreLeConcluse`, `copiaDopoLaRevocaNonTorna` |
| **2 · bloccante** annullamento sopra una copia pronta | Ignorato: se PampAI moriva prima del ritiro, al riavvio la copia tornava | `cancelled`, `not_authorized`, `consent_required` e `result_gone` sopra un `done` lo rilasciano. Una scadenza o un'interruzione no | `scartoSopraUnaFinitaLaRilascia`, `annullataAlTraguardoNonTorna`, `esitoTardivoNonSovrascrive` |
| **3 · importante** sì permanente senza la sua modifica | Salvato al tocco: restava se l'attesa scadeva in quell'istante o se PampAI moriva | Si scrive quando il ponte chiama `approve`, cioè quando ha ricevuto il sì. Nel dubbio si perde e si richiede | `siPermanenteSoloSeRicevuto` |
| **4 · minore** lavoro di un altro archivio | Passavano solo app e `opId` | Passa anche l'impronta di archivio, app e `opId`. Il lavoratore la confronta con l'archivio aperto adesso | `lavoroDiUnAltroArchivioNonParte` |

**Cosa cambia col punto 3:** se Room non scrive il sì permanente la modifica parte lo stesso, perché l'utente ha consentito, e la volta dopo si
richiede. Prima valeva come un no. Rispondere al foglio adesso non tocca il disco.

### Dopo la seconda revisione

La revisione su `ef6f6c15` ha detto ancora **non regge**, su casi più stretti. I rilievi 1 (revoca) e 4 (archivio) della prima erano chiusi. Ho riletto
i cinque nuovi sul codice nostro e dell'engine: erano tutti veri.

| Rilievo | Prima | Adesso | Prova caduta senza la correzione |
|---|---|---|---|
| **1 · bloccante** l'indirizzo già dato restava leggibile | Scarto salvato in Room, PampAI muore prima del ritiro: al riavvio l'indice riprendeva la voce e il provider la serviva senza guardare la ricevuta | `PampaiResultIndex.all()` toglie le voci `edit` rilasciate, scartate o di un'app in revoca. Senza voce il registro toglie anche il file. Se le ricevute non si leggono non si cancella niente, e gli indirizzi restano chiusi finché lo stato non legge la ricevuta | `annullataAlTraguardoNonTorna`, `revocaIncompletaAlRiavvio`, `ricevuteIlleggibiliCopieChiuseMaSalve`, `indiceSenzaLeFotoScartate` |
| **2 · importante** consegna durante una revoca | Fra `cominciaRevoca` e il no dell'ospite una modifica viva mandava `done` con l'indirizzo | `PampaiResultIndex.put` rifiuta la voce nella stessa transazione in cui legge la revoca. Il ponte chiude `no_space`: niente indirizzo, nessun secondo invio, la spesa resta | `consegnaDuranteLaRevocaNonEsce` |
| **3 · importante** sì permanente di un'altra modifica | Era per app e modello: quello di una modifica chiusa restava, e lo scriveva la conferma di un'altra. Una revoca poteva infilarsi fra la lettura e la scrittura | Sta accanto al piano della sua modifica e se ne va con lei (`PianiFoto`). Prenderlo e scriverlo è un passo solo, escluso con la revoca | `siPermanenteSoloSeRicevuto`, `siPermanenteLegatoAllaSuaModifica` |
| **4 · importante** rete senza Internet | Bastava una rete collegata, e un errore valeva sì | `EngineNetwork.current(...).online` dell'engine: rete **provata da Android**, e un errore vale no. La trascrizione resta com'era | `senzaReteNessunaModificaParte`, `soloUnaReteCheArrivaAInternet` |
| **5 · importante** tetto contato su una lista vuota | Se il ponte perdeva la lettura e un'altra domanda rimetteva in pari i conti, `accepted` passava oltre il tetto | `RicevuteFoto` riconta minuto e giorno nella transazione di `accepted`, con le finestre del ponte | `letturaPersaNonSuperaILimiti`, `limitiContatiConLAccettazione` |

**La regola del sì permanente** (decisa dal coordinatore): vale da quando il ponte l'ha ricevuto, anche se poi la modifica si ferma per la rete o per altro.
La persona ha detto sì a quel modello. Se il ponte non l'ha ricevuto non resta niente e si richiede.

**Trovato scrivendo le prove:** due domande nello stesso istante potevano far partire due rinnovi del catalogo. Guardare l'ora e prendersi il turno adesso è
un passo solo (`rinnoviInsiemeUnoSolo`).

**Limiti che restano:**

- **Revoca, il motivo:** l'app legge `no_space`, che non è quello vero. Il ponte non lascia dirne un altro a quel punto.
- **Revoca, l'ordine:** se la voce entra nell'indice un attimo **prima** di `cominciaRevoca`, l'indirizzo esce. Vale come una foto consegnata prima del no, e smette
  di aprirsi quando l'ospite salva il no. In mezzo è leggibile.
- **Sì permanente, fino a P-128:** il ponte non dice di quale modifica parla. Se A è già chiusa e la sua conferma arriva in ritardo, può scrivere il sì appena
  dato in B, se B è viva. È lo stesso modello e la stessa persona, ma B potrebbe ancora scadere.
- **Tetto superato:** l'app legge `failed` e non `limit_reached`. Il ponte traduce così ogni errore del deposito.
- **VPN:** conta la rete sotto, se Android la mostra. È la regola dell'engine.

### Com'è fatto

| File (`assist/foto/`) | Cosa fa |
|---|---|
| `OspiteFoto.kt` | Monta l'ospite dell'engine coi pezzi di PampAI, finisce al riavvio le revoche lasciate a metà, rinnova il catalogo |
| `ModificaFotoPampai.kt` | Le risposte al ponte: cosa si può fare, il sì, l'ultimo controllo (`prepare`), l'invio |
| `PianiFoto.kt` | Le ricevute come le vede il ponte, col piano di ogni modifica viva e il sì permanente letto nel suo foglio. **In più rispetto all'elenco del brief** |
| `ConfermeFoto.kt` | Le attese del sì, con un gettone che vale una volta. Chi mostra la domanda è un'interfaccia: la riempie la tappa 4 |
| `ApprovazioniFoto.kt` | I sì della tastiera ai modelli dal prezzo ignoto (H4) |
| `LavoroFoto.kt` | Il lavoro accelerato di Android, unico e mai ripetuto, e il suo avviso muto |

- **Il piano si fissa mentre si scrive `accepted`**, prima di leggere la foto. `prepare` lo confronta con quello che il ponte ha accettato e
  con le scelte di adesso, `edit` usa quello. Un modello cambiato e rimesso com'era ferma la modifica.
- **Al più un invio per `opId`.** Lo tengono quattro cose: il lavoro vivo nell'ospite, la ricevuta in Room, il piano che si usa una volta e la
  prenotazione con l'ID stabile. La prenotazione è provata **da sola**, riaprendo la ricevuta a mano dopo ogni riavvio. Le altre tre le ho viste solo insieme.
- **Senza rete (N1)** `prepare` risponde `failed` con motivo `not_sent`, «Non è partito niente»: la ricevuta non passa a `editing`, non si
  prenota niente e il posto del **tetto condiviso** resta libero. Il posto del giorno **dell'app** invece si perde: lo conta il ponte (P-123).
- **Se la rete cade dopo quel controllo** il segno della partenza è già scritto: risulta forse speso, con «Addebito da verificare» e un posto occupato.
- **Rinnovo del catalogo (N8):** uno alla volta, fuori dalla risposta all'app, al massimo uno ogni 15 minuti per servizio anche se non serve.
- **L'indice dei risultati** (`assist/transcribe/PampaiResultIndex.kt`) è lo stesso della trascrizione, ma per le voci `edit` guarda le ricevute e le revoche.
- **`PampaiAssistHosting`** accetta `photosFactory`. Il costruttore usato dall'app non la passa.

### Le scritture della R39 che il deposito rifiutava

Il `put` della tappa 1 era giusto per la R38.

| Scrittura del ponte | Prima | Adesso |
|---|---|---|
| `editing` una seconda volta, con la misura della foto | Rifiutata: dopo una caduta si perdeva se c'era una zona | Accettata solo se porta la misura. Un lavoratore rilanciato non ce l'ha e si ferma come prima |
| `done` sopra una ricevuta già chiusa, quando ritrova la copia (P-109) | Ignorata: la copia si riconsegnava, ma la ricevuta restava fallita | Accettata solo se era pagata, non rilasciata, e chiusa per ritardo, caduta o indice non scritto |
| Scarto di una di queste | Ignorato: dopo un riavvio l'app leggeva ancora «in ritardo» | Scritto, e non torna più |

### Cosa copre ogni prova

«Rossa» dice con quale pezzo spento è caduta **per il motivo giusto**. «Nudo» è il giro con le regole di PampAI spente insieme. Dove la protezione è
dell'engine, che non si tocca, la condizione l'ho tolta dal lato della prova: è scritto «banco».

| Prova | Cosa copre | Rossa |
|---|---|---|
| `tastieraSiNotesNo` | Tastiera sì e senza domande, Notes rifiutata prima della foto, i sì delle due funzioni separati **nei due versi** | elenco, revoca e riconciliazione di Notes, revoca delle foto |
| `galleriaPrimoSiPoiOgniSpesa` | Un foglio solo, poi un sì per ogni spesa, gratuita senza domande, avvisi spenti, nessun `confirmUri` nello stato **e negli eventi** | nudo, avvisi, avvisi alla tastiera, `confirmUri`, ritiro |
| `siDopo90Secondi` | La foto si legge subito e il sì può arrivare dopo. Oltre 120 s scade, un sì tardivo non vale e **la domanda non si ritrova più** | nudo, attesa che resta |
| `secondaConSiDopo50Secondi` | I 60 s di coda partono dal sì | nudo |
| `secondaConfermataInCoda50Secondi` | 50 s in coda vanno bene, 60 no, senza spesa | nudo |
| `nonFidataGratisNoSenzaSpesa` | Testo non dell'utente: si chiede anche se è gratis, e **al modello gratuito** arriva nel recinto | nudo, recinto |
| `tastieraLavoraMentreGalleryAspetta` | Chi aspetta un sì non occupa il posto | nudo |
| `galleriaMuoreERiprendeEntroUnOra` | A chi è morto non arrivano più eventi. Riconsegna entro l'ora senza allungarla, un'altra app non legge, rilascio ripetibile | banco: l'app che non muore |
| `soloGratisZeroReteEZeroLetture` | `image_free_only` senza aprire la foto | nudo |
| `prezzoIgnotoConTettoPrimaDelFile` | `price_unknown_with_cap` senza aprire la foto | nudo |
| `limiteGlobaleBloccaLeFoto` | `not_ready` col motivo dei limiti | nudo |
| `motivoFatturazioneNelloScope` | Il motivo della chiave passa intero all'app | nudo |
| `tettoFinitoInCodaNonRisultaSpeso` | Tetto finito in coda o all'ultimo. A cavallo di mezzanotte la spesa va al **giorno dell'invio** e il tetto di oggi ne tiene conto | nudo |
| `attesaDelServizioNonRisultaSpesa` | Un 429 ferma la seconda senza spesa e senza rinvio | nudo |
| `cambioModelloPrimaDiEditing` | Cambiato, o cambiato e rimesso, prima e durante la preparazione | ultimo controllo senza piano |
| `mascheraIlleggibileZeroInvii` | Dieci selezioni rotte, mai «tutta la foto» | banco: la selezione persa |
| `mascheraSoloGalleryEOrigine` | Niente selezione dalla tastiera. Senza origine, la tastiera vale in sottofondo | nudo, banco |
| `ritaglioERicomposizionePampai` | Parte solo il ritaglio, senza metadati, in una forma che torna uguale. Fuori dalla zona nessun pixel cambia | proporzioni, frase per il modello |
| `codaESorgenteFerma` | Una foto che non arriva si chiude dopo 60 s e libera il posto, coda in ordine fra le app | **mai**: tutta dell'engine |
| `quotaFinitaOLavoroTardivo` | Android rifiuta o parte tardi: `busy` senza spesa. Che il lavoro si chieda con `DROP_WORK_REQUEST` lo guarda `lavoroAcceleratoUnicoSenzaContenuti` | banco: il rifiuto taciuto |
| `riavvioNeiPuntiDiSpesa` | PampAI muore in **otto** punti, anche **fra la risposta e il saldo**: esito, posto, consumo, nessun altro invio. E il registro da solo, senza la ricevuta | riconciliazione nei due versi, registro |
| `morteFraIndiceERicevuta` | Copia nell'indice e ricevuta no: si ritrova con zona, servizio e **ID del modello**. Larghezza e altezza **non** le copre: se mancano, l'engine le rilegge dal file | misure |
| `revocaIncompletaAlRiavvio` | Una revoca a metà si finisce prima di riconsegnare, anche con l'indice illeggibile o col no già salvo. **L'indirizzo già dato non si apre** | 6 interruttori, indice |
| `indiceIlleggibileNonSvuotaIFile` | I file pagati restano e tornano consegnabili. Dopo il rilascio il file non c'è più, **nemmeno riaprendo l'indice** | recupero |
| `senzaReteNessunaModificaParte` | N1 **col controllo vero di Android**: nessuna rete, e un Wi-Fi che non porta a Internet | rete, rete provata |
| `consegnaInRitardoNessunNuovoInvio` | Ritardo, stesso `opId` di nuovo, lavoro rilanciato, riavvio, rilascio: un invio e un consumo | recupero |

**In più, nell'ospite:** `ricevuteIlleggibiliCopieChiuseMaSalve`, `consegnaDuranteLaRevocaNonEsce`, `soloUnaReteCheArrivaAInternet`, `rinnoviInsiemeUnoSolo`,
`siAPrezzoIgnotoUnaVoltaSola`, `siPermanenteSoloSeRicevuto`, `scadutaEScartataResta`, `copiaDopoLaRevocaNonTorna`,
`annullataAlTraguardoNonTorna`, `letturaPersaNonSuperaILimiti`, `cambioMentreSiAccettaNonParte`, `stessoIdUnSoloInvio`,
`rinnovoCatalogoUnaVoltaOgniTanto`, `formaDiversaPagataUnaVoltaSola`, `reteCadutaDopoIlControlloRestaIncerta`.
**Nel lavoro:** `lavoroAcceleratoUnicoSenzaContenuti`, `lavoroUnaVoltaMaiRiprova`, `lavoroDiUnAltroArchivioNonParte`, `capacitaNonPubblicaNellAppVera`,
`fotoGuasteNonFermanoLOspite`. **Nel deposito:** `limitiContatiConLAccettazione`, `indiceSenzaLeFotoScartate`,
`siPermanenteLegatoAllaSuaModifica`, `zeroDiUnAltroModelloNonVale`, `misureERecuperoSoloDoveServe`, `pianoVivoQuantoLaRicevuta`,
`scartoSopraUnaFinitaLaRilascia`, `revocaFinitaNonRiapreLeConcluse`.

**Mai viste rosse**, per intero: `codaESorgenteFerma` e `stessoIdUnSoloInvio`, dove ferma tutto l'engine, e `reteCadutaDopoIlControlloRestaIncerta`, che
descrive com'è e non protegge una regola nostra.

### Difetti e limiti dell'engine R39

In `engine-ai-bridge/…/assist/`, tranne dove è scritto. Niente ripieghi in PampAI. Le prove saltate le ho viste tutte **rosse sulla R39**.

| Arriva con | Dove | Cosa | Prova saltata |
|---|---|---|---|
| **R39.1** (MG-35) | `AiAssistImageEditHost.kt:465,1254,1387` | Passato un minuto dalla scadenza il lavoro esce dalla memoria, e uno scarto non ferma più la consegna in ritardo | `scartataDopoUnAltroMinutoNonResta` |
| **R39.1** | `AiAssistHost.kt:532`, `AiAssistImageEditHost.kt:1437` | Il consenso si timbra quando si pubblica e non quando si accetta: dopo un sì nuovo si pubblica la foto scaduta di prima della revoca. La correzione 1 non la riconsegna, ma il file resta da noi fino alla scadenza | `nuovoSiNonPubblicaLaFotoVecchia` |
| **R39.1** | `AiAssistImageEditHost.kt:1376` e seguenti, `release` | Uno scarto con l'indice illeggibile non si scrive, e la copia torna consegnabile | `scartataConIndiceIlleggibileNonTorna` |
| **R40** (P-122) | `AiAssistImageEditHost.kt`, `stop` | Scrive la ricevuta e manda l'evento prima di ritirare la copia. Ci copre la correzione 2 | — |
| **R40** (P-123) | `AiAssistImageEditHost.kt:443` | Il tetto del giorno per app conta anche le accettate chiuse senza spesa | `senzaReteIlPostoDellAppResta` |
| **R40** (P-124) | `engine-ai/…/ImageEditProvider.kt:28` | `ImageEditRequest` non ha le proporzioni: una forma diversa esce `misaligned` **dopo la spesa** | `proporzioniChiesteAlServizio` |
| **R40** (P-125) | `AiAssistImageEditHost.kt:163` | Al riavvio una ricevuta in `editing` si chiude «forse speso» anche se non è mai partita. PampAI lo sa, l'app no | — |
| **R40** (P-126) | `AiAssistImageEditHost.kt:272,903` | Un `limit_reached` detto da `capabilities` perde l'attesa | — |
| **R40** (P-127) | `AiAssistConsent.kt:177` | Il no per le foto si salva con `apply()`: se PampAI muore subito dopo, al riavvio può risultare ancora sì. La revoca in due tempi lo copre solo se comincia da `RegoleFoto` | — |
| **R40** (P-128) | `AiAssistImages.kt:376`, `approve` | Non dice di quale modifica è il sì permanente. Nel R40 sarà un metodo nuovo con un corpo di serie. La correzione 3 serve lo stesso adesso | — |
| **R40** (P-129) | `AiAssistImageEditHost.kt:296,371` | Se l'elenco delle ricevute non si legge, il ponte conta i limiti su una lista vuota. La correzione 5 serve lo stesso adesso | — |

**P-123, deciso:** un no dell'utente dopo l'accettazione e una conferma scaduta **contano** nel tetto del giorno, come dice il brief (§ 3, punto 4). Non conterà una
modifica fermata da noi, per esempio senza rete. Con la R40 vanno cambiati insieme il ponte e il conto di `RicevuteFoto.haPosto`.

**Scarto con l'indice illeggibile (R39.1):** dopo lo scarto lo stato continuerà a dire `interrupted` e il rilascio risponderà 0. La prova guarda solo che la copia non torni.

### Fallimenti incontrati

1. **Compilazione:** `in` su una `ConcurrentHashMap` guarda i valori e non le chiavi. Poi quel pezzo è stato tolto, perché non serviva.
2. **Interruttore che non compilava.** Nello stesso giro il conto leggeva gli XML vecchi e diceva «1.796 prove, 0 rosse» dopo una build fallita.
   Ora gli XML si svuotano prima di ogni giro.
3. **Sette prove rosse per colpa del banco:** aspettavano il servizio senza far girare il ponte. Corrette e riviste rosse per il motivo giusto, dove un pezzo
   di PampAI le fa cadere.
4. **`morteFraIndiceERicevuta`:** il servizio finto rispondeva con una foto di un'altra forma, e il ponte la scartava.
5. **`stessoIdUnSoloInvio` rossa una volta**, senza un interruttore che la riguardasse. Causa: leggevo l'esito del lavoro prima che la sua
   coroutine finisse. Ora lo aspetta.
6. **Cinque interruttori non facevano cadere niente**, perché la condizione accanto copriva il caso. Le prove ora li distinguono.
7. **`riavvioNeiPuntiDiSpesa` rossa dopo la revisione**, per colpa della prova: copiava il file `-shm` dentro la scrittura del saldo, Windows lo tiene bloccato e
   il saldo falliva davvero. Ora non lo copia, SQLite lo rifà.
8. **Due prove sulla maschera** cadevano con un errore di conversione invece che col motivo. Sistemate e riviste.
9. **`AlertsOfferTest.beforeAndroid13OnlyIfSilenced`, rossa in una suite su quattro corse di `core-assistant`:** memoria finita. Il modulo fa girare 1.848
   prove in un processo solo coi 512 MB di serie, e quella prova carica un secondo Android intero. **Non sono le prove nuove:** misurato, a fine corsa il
   processo trattiene 480 MB senza le due classi nuove dell'ospite e 481 con. Era già al limite. **Corretto in `fd12e1b9`:** 1 GB.
10. **`OpenRouterSttSettingsTest.sttChoicePersistsAcrossRecreation`, in `feature-assistant`, rossa in 4 corse vere su 4 del modulo intero sul commit finale.**
    **Il difetto c'era già:** ripetendo il caso esce uguale su `39f52ecb`. La prova aspetta rileggendo le preferenze di continuo mentre l'app finta le scrive. DataStore alza
    la versione prima di sostituire il file: chi legge in quell'istante lo riapre, Windows rifiuta la sostituzione (`AccessDeniedException`) e la scrittura si
    perde. Su Android un file aperto si sostituisce, quindi è un difetto della prova e non dell'app.

    | Misura, con una copia provvisoria della prova poi tolta | Esito |
    |---|---|
    | 1.000 scritture DataStore da sole, senza codice di PampAI | 0 perse senza lettori in tutte le corse, da 2 a 48 con uno o due lettori |
    | Il caso ripetuto sulla partenza `39f52ecb` | 8 rossi su 180, tutti con quella traccia |
    | Il caso ripetuto su `86b19f96` | 14 su 180. Con una corsa rimasta fuori dalla coda, 21 su 240 |
    | Lo stesso caso che aspetta lo stato del ViewModel invece del file | **0 su 60** |
    | Modulo intero su `39f52ecb` | Verde in 2 corse vere. Una terza non conta: punto 13 |
    | Modulo intero su `86b19f96` con quella correzione, poi tolta | **997 prove, 0 rosse** |

    **Resta aperto un punto:** nel modulo intero l'ho vista cadere solo sul ramo. Nel caso ripetuto la differenza può essere caso (p = 0,27, e 0,12 con la corsa
    in più). Dal codice, la prova non esegue nessuna riga cambiata in questa tappa: i tipi toccati li carica soltanto. Perché qui cadesse così spesso non lo so.
    **Corretto dal coordinatore in `fd12e1b9`,** con quella correzione.
11. **`ResearchSchedulerTest.failedReadRestartsWhenItPasses`, rossa una volta** in una corsa **senza** le prove dell'ospite, con la stessa traccia. Anche
    lei legge e scrive insieme. Qui però la causa la deduco dalla traccia, non l'ho misurata.
12. **Un verde che non valeva.** La prima suite sulla partenza è finita in 36 secondi: Gradle aveva ripreso il risultato dalla sua cache. Da lì ho usato
    `--rerun`. Una corsa rossa non va in cache, una verde sì: ripetere finché passa, senza `--rerun`, non prova niente.
13. **Crash della JVM delle prove, una volta, su `39f52ecb`:** violazione di accesso in `jvm.dll` dentro il compilatore C2 (JDK Microsoft 17.0.18), senza risultati.
    Non c'entra il nostro codice. Il log è in `D:/pampai-build/f12-27a-r39/log/hs_err_pid83980.log`.
14. **`copiaDopoLaRevocaNonTorna` rossa dopo la seconda revisione**, per colpa della prova: aspettava la copia chiedendola all'indice, che adesso la toglie mentre
    la legge. Ora guarda in Room, e prova anche l'indirizzo dopo il riavvio.
15. **Una prova che passava per il motivo sbagliato**, trovata rileggendola prima di lanciarla: il rifiuto dell'indice lancia la stessa eccezione che Room dà sul
    filo principale. Ora si guarda il motivo.
16. **`rinnoviInsiemeUnoSolo` restava verde anche senza il lucchetto:** la prova non raggiungeva la corsa. Ora il codice legge la pausa prima dell'ora, con lo stesso
    comportamento, e la prova cade.
17. **Una corsa finita fuori dalla coda**, sempre mia: quattro build in un comando solo avevano superato il limite di tempo, e il runner era morto lasciando vivo il suo Gradle.
    Ho aspettato che finisse prima di rilanciare. Da lì le corse lunghe vanno in background.

### Scostamenti dal brief

1. **Proporzioni e lato lungo aggiunti ora** e non alla R40. Senza, una zona tornerebbe con una forma diversa dal ritaglio e il ponte la butterebbe
   **dopo averla pagata**. Riducono il caso ma non lo tolgono: finché non c'è P-124 il servizio non sa in che forma rispondere. Sono le dieci su cui
   concordano la [pagina del modello](https://ai.google.dev/gemini-api/docs/models/gemini-3.1-flash-lite-image) e quella di
   [Google Cloud](https://docs.cloud.google.com/gemini/platform/models/capabilities/image-generation). La prima parla anche di quattordici senza
   elencarle: le quattro in più restano fuori. Le ho lette attraverso una ricerca, non provate col servizio: ricontrollarle prima dell'invio pagato del § 10.
2. **Il rinnovo del catalogo parte anche da `assist_scope`.** Il § 5 lo vietava, l'aggiunta R39 (N8) lo chiede: vince l'aggiunta.
3. **Il sì permanente si scrive dopo e non prima.** Il § 4 chiedeva di salvarlo prima di rispondere sì. La revisione ha mostrato che così sopravvive alla
   sua modifica.
4. **`AssistRevocationCoordinator` non è toccato:** nel brief è della tappa 4. Qui c'è solo la fine di una revoca interrotta.
5. **Il motivo dei limiti globali** esce nello scope ma non da un rifiuto all'ultimo momento: il ponte lascia passare solo i suoi motivi.

### Deciso

- **Revoca interrotta** dalla morte di PampAI: finisce come «Nega» per le foto, anche se era «Dimentica». Alessio lo sa.
- **Memoria delle prove** di `core-assistant`: 1 GB, in `fd12e1b9`.
- **P-123:** vedi «Difetti e limiti dell'engine».

Niente resta da decidere ad Alessio in questa tappa.

### Cosa serve alla tappa 4

- Un `PresentatoreFoto` vero: `raggiungibile()` dice se un avviso o un foglio si può mostrare, `mostra` e `ritira` non decidono niente.
- La risposta dell'utente va a `ConfermeFoto.rispondi(gettone, si)`, che si può chiamare dal filo principale. `inAttesa(gettone)` dice se la domanda vale ancora.
- **Tutto il resto no.** `RicevuteFoto` e `ApprovazioniFoto`, se le chiama il filo principale, leggono Room con `runBlocking` e lo tengono fermo
  finché il disco risponde. `RegoleFoto` dal filo principale lancia. Il foglio e le impostazioni devono passare da IO.
- La revoca dalle impostazioni: `RegoleFoto.cominciaRevoca` → no salvato dall'ospite → `finisciRevoca`.
- `photosFactory` nel costruttore dell'app **solo alla fine**: `capacitaNonPubblicaNellAppVera` cadrà, ed è giusto così.

### Non verificato

- Niente su telefono o tablet: lavoro accelerato vero, avviso prima di Android 12, `AiAssistContentFileReader` con una galleria vera.
- Il controllo della rete gira con le reti finte di Robolectric: un portale da confermare o una VPN veri no.
- Un salvataggio dei consensi che fallisce durante la fine di una revoca è solo letto, senza una prova.
- `AiAssistContentFileReader` e il nome dell'archivio sono i valori di serie di `OspiteFoto.crea`: il banco li sostituisce.
- L'annullamento al traguardo è provato scrivendo nel deposito quello che il ponte scrive, non facendo morire PampAI in quell'istante preciso.

### Dove attaccare per primi

1. **`PampaiResultIndex.all` e `put`:** cosa resta nell'indice e cosa no. Va cercata una foto pagata che sparisce senza che l'app l'abbia scartata, o un indirizzo
   di una scartata che si apre ancora. È anche l'indice delle trascrizioni.
2. **`RicevuteFoto.put`:** la chiusura non è più sempre l'ultima parola. Va cercato un annullamento, un rilascio o una revoca che possa tornare `done`, e al contrario
   una scadenza che butti una copia pagata.
3. **`PianiFoto`:** il sì permanente e il piano vivono insieme. Va cercato un sì scritto senza il suo foglio, o un invio con un modello o un prezzo diverso.
4. **La finestra dopo `prepare`:** se la rete cade o il tetto finisce lì, la ricevuta dice «forse speso» anche se niente è partito.
5. **`finisciRevoche`:** gira prima che un'app possa chiamare. Se lancia o si ferma, quell'app deve restare chiusa e le altre no.

# Tappe 1 e 2

Ramo `f12/27a-modifica-foto`, base `f901ecc8`, engine `2f13ea06` (R38) in sola lettura. Solo le tappe 1 e 2 del
[brief](F27a-brief.md): **niente capacità pubblica, niente tasti, nessun invio vero, spesa zero.** Nessuno chiama ancora
queste classi, quindi in PampAI non cambia niente da vedere. I quattro file di ripiego R38 del § 8 non sono stati creati.

## Commit

| Commit | Cosa |
|---|---|
| `fcbc40c2` | Room v18: ricevute, regole per app, origine del costo nei consumi |
| `1d880681` | Regola di `put`, revoca in due tempi, conti chiusi all'avvio |
| `9b61fe90` | Modello delle foto scelto a mano con la sua revisione, listino datato |
| `38fb4ad0` | Scelta, via delle foto nel registro delle spese, invio |
| `8669db73` | Prova: la prenotazione passa dalla guardia del tetto giornaliero |
| `efd74b63` | Tolte le misure in pixel non verificate |
| `aa80a36c` | Attesa delle chat dopo un limite: al massimo un giorno |
| `538ac7f5` | Chiusi i punti del primo critico |
| `2dc0e6dd` | Brief: zero solo se gratuito, N1 nella tappa 3, N9 nella 5 |
| `5bb11963` | Attesa della dettatura dopo un limite: al massimo un giorno |
| `995bc7f9` | Chat: una risposta riuscita non si perde se fallisce la pulizia finale |
| `2a2b869f` | Chiusi i punti del secondo critico |
| `45b432a2` | Consumi delle chat: una riga che non si scrive non chiude l'app e non butta la risposta |
| `a4fe923c` | Correzioni per Notes: un consumo non scritto non butta la correzione arrivata |
| `3e4df6b0` | Chat: un salvataggio fallito non butta la risposta arrivata |
| `1a2f2e9e` | Avvio: due pulizie insieme non chiudono più l'app |
| `b1392d38` | Consumi: il tipo dell'errore, mai la frase del servizio |
| `2a3896d8` | Prova della risposta non salvata con la transazione vera di Room |
| `9f2b7404` | Aggiornamenti automatici: una lettura fallita non chiude l'app e si riprova |
| `1c231de4` | Avvio: un pezzo che non si costruisce non chiude l'app |

## Dopo il primo critico

Per il [primo critico](revisioni/F27a-verifica1-opus.md) reggono tutte e due le tappe, con otto punti da chiudere prima della terza.
Sono chiusi. La terza colonna è la prova che **cade sul codice di prima**: le ho scritte e viste cadere prima di correggere.
C5 e N4 stanno nella stessa prova, che prima si fermava già sullo zero: per N4 valgono gli interruttori qui sotto.

| Punto | Adesso | Prova caduta prima |
|---|---|---|
| **C1** foto pagata persa nella pulizia | Un errore nel togliere la riga del primo piano non esce più | `fotoPagataSopravviveAllaPulizia` |
| **C2** una lettura fallita spegne le foto | `ModelliFoto.stato()` prova da sola a rimettersi in pari, se i dati sono pronti. Se Room fallisce ancora resta `not_ready` | `letturaPersaSiRimetteInPari` |
| **C3** conto aperto fino al riavvio | Conta l'esecuzione viva (`active`). In più, un saldo o una liberazione non scritti segnano «da rivedere», e la prossima domanda sullo stato chiude il conto | `contoApertoSiChiudeDaVivo` |
| **C4** gratuito con un prezzo vecchio | Gratuito solo con un catalogo di meno di un giorno. Senza data, più vecchio o con la data nel futuro: `not_ready` | `gratuitoSoloConCatalogoFresco` |
| **C5** zero detto dal servizio | Vale solo se il modello è provato gratuito. Altrimenti stima, ignoto o incerto | `costoDettoSoloSeCredibile` |
| **C6** stesso piano inviato di nuovo | Il piano si consuma all'inizio di `invia`, anche se poi si ferma prima di prenotare | `pianoUsatoUnaVoltaSola` |
| **C7** attesa senza fine, foto | Al massimo 24 ore quando si scrive. Quando si legge: R2 | `attesaMassimaUnGiorno` |
| **C7** attesa senza fine, chat | Al massimo 24 ore. Nient'altro cambia | `chatWaitLastsOneDayAtMost` |
| **C8** protezioni senza prova | Vedi sotto | — |
| **N4** numeri impossibili | Token negativi o sopra 10 milioni non entrano né nel registro né nei consumi. Un costo detto sopra 100 USD non si crede | `costoDettoSoloSeCredibile` |
| **N5** gratuita interrotta dalla morte | 0, `gratuito`, letto dalla ricevuta | `gratuitaInterrottaCostaZero` |
| **N7** selezione e byte | Byte senza selezione dichiarata: mai. Selezione senza byte: mai, ai modelli che la usano da sé | `selezioneEByteVannoInsieme` |
| **N8** annullata che esce come «senza il sì» | Esce `cancelled` | `chiusaDopoLaPrenotazioneNonParte`, `chiusaPrimaNonPrenota` |
| **N10** codice inutile | Tolti `StatoFoto.editor`, `StatoFoto.catalogo` e `PHOTOS_UPDATED`. `editor()` dà solo il client | — |

**C8, le protezioni.** Il critico ne ha contate 17 scoperte su 52, ma l'elenco completo non è nei suoi file: ne nomina sette righe.
Ho quindi rifatto il giro da capo, spezzando ogni condizione: **104 protezioni spente una alla volta, 55 scoperte** sul codice di prima.

- **41 hanno ora una prova**, comprese tutte e sette le righe del critico. Sono prove che passavano anche prima, perché la protezione
  c'era già, e cadono se la si toglie. Quella urgente, la modifica chiusa fra prenotazione e
  partenza, è `chiusaDopoLaPrenotazioneNonParte`.
- **14 tolte:**
  - `accepted` controllato in tre punti: una riga non accettata è sempre `failed`;
  - partenza già segnata, revoca e revisione alla prenotazione: le ferma il segno della partenza, all'ultimo istante;
  - annullamento dopo la prenotazione: lo guarda già l'engine prima di aprire la connessione;
  - revoca in corso nel confronto col piano: una revoca alza sempre la revisione;
  - riga esistente prima di inserire `accepted`: l'inserimento lancia da solo;
  - modello sparito con «Solo modelli gratuiti» e client assente: coperti dalla condizione accanto;
  - maschera tolta ai modelli che non la usano: lo fa già l'engine, e la prova guarda il corpo inviato;
  - due sostituite: il limite contro l'overflow dell'attesa (ora 24 ore) e quello sulla durata negativa (ora si misura con un
    orologio che non torna indietro).

Una l'avevo tolta e l'ho rimessa: il secondo trasporto nella stessa via. Il registro lo rifiuta, ma se Room fallisse proprio lì si
libererebbe il posto di quello già partito. Ora ha la sua prova (`saldoRipetutoUnConsumo`).

**Giro rifatto dopo le correzioni:** 105 interruttori, uno solo non visto, la maschera, che per questo è fra le tolte. Il secondo
trasporto, rimesso dopo, l'ho controllato a parte. Quindi ogni protezione rimasta, di quelle provate, fa cadere almeno una prova.

**Restano così, per scelta:**
- **N2:** chiave di OpenRouter cambiata e rimessa senza che nessuno guardi in mezzo. Il piano resta valido: stessa chiave, stesso prezzo.
- **N3:** un catalogo riscritto nei millisecondi dell'invio può dare un falso `model_changed`. Nessuna spesa, si riprova.
- **N6:** un tetto di token del Profilo messo dopo una foto senza token ferma le chat per quella finestra, come già dopo una dettatura.
- **N11:** `released` vince sullo stato nella ricevuta. Il ponte R38 non manda nessuna delle due combinazioni strane.

**Aggiunti dopo, decisi dall'orchestratore.** Le due prove sono cadute sul codice di prima.
- **Dettatura** (`foregroundSpeech`): l'attesa dopo un limite va sulla chiave delle chat, e ora ha lo stesso massimo di 24 ore.
  Prova: `dictationWaitLastsOneDayAtMost`.
- **Chat** (`foreground`): un errore nella pulizia finale non prende più il posto della risposta, di un annullamento o dell'errore
  vero. Prova: `failedCleanupKeepsChatOutcome`.

## Dopo il secondo critico

Il [secondo critico](revisioni/F27a-verifica2-opus.md) ha trovato un bloccante e altri punti più piccoli. Sono chiusi, ognuno con una
prova vista cadere prima.

| Punto | Adesso | Prova caduta prima |
|---|---|---|
| **R1** foto arrivata, conto non scritto | La foto si consegna. Il conto resta aperto, ferma le foto nuove e si chiude come `incerto` alla prossima domanda sullo stato. Vale solo per una foto arrivata: prima della partenza un conto che non si scrive ferma tutto, e un invio finito male resta un errore | `contoApertoSiChiudeDaVivo`, `saldoNonScrittoNonRiparte` |
| **R1** chat, lavori e dettatura | Avevano lo stesso difetto, ora la stessa regola. Vedi sotto | `answerArrivesWhenAccountIsNotWritten`, `wholeChatSurvivesUnwrittenAccounts`, `imageDescriptionSurvivesUnwrittenUsage` |
| **R2** attese oltre 24 ore | Il massimo vale anche quando l'attesa si legge. Una più lontana si accorcia a un giorno da quando la si guarda **e si salva**, così poi scorre. `BudgetLedger.reserve` non cambia: l'attesa si sistema un attimo prima | Foto `attesaLontanaVistaComeUnGiorno`, chat e dettatura `farWaitIsReadAsOneDay`, aggiornamenti `farCooldownIsReadAsOneDay` |
| **R3** riga del primo piano rimasta | `hasForeground()` toglie le righe dei lavori finiti, quindi la prossima volta che un aggiornamento prova a partire. Se Room non risponde ancora si riprova dopo un minuto | `finishedForegroundRowDoesNotStopUpdates`, `leftoverForegroundRowIsRemoved` |
| **R4** «Solo modelli gratuiti» e catalogo | Per OpenRouter, con la chiave presente e il catalogo che manca o aspetta: `not_ready` con `daRinnovare`. Resta `image_free_only` se il modello costa davvero, se manca la chiave e per Gemini, dove decide la fatturazione | `soloGratuitiCatalogoDaRinnovare` |
| **N5** partenza già segnata | Esce `failed` e non «senza il sì» | `partenzaGiaSegnataNonEUnaRevoca` |
| **N6** pulizia di dettatura e lavori | Come le chat: un errore lì non prende il posto del risultato | `failedCleanupKeepsDictationAndJobs` |

**R1 nelle chat e nella dettatura: che cosa ho trovato.**
- **Chat e lavori di ricerca** (`Adapter`): se il saldo non si scriveva, la risposta arrivata si buttava. Corretto, anche per Gemini in
  dettatura e per le domande delle altre app, che passano da lì.
- **Dettatura** (`foregroundSpeech`): uguale, si buttava il testo. Corretto.
- **Riga dei consumi delle chat** (`UsageRepository`): si scrive a parte e l'errore non lo prendeva nessuno. Su Android
  questo **chiude l'app**: l'errore che esce l'ho visto nella prova, la chiusura su un telefono no. Nella descrizione di una foto
  per una chat buttava invece la descrizione. Corretto: il consumo non scritto si perde, come già per le altre app, e la risposta
  resta.
- **Differenza con le foto:** qui nessuno chiude il conto dopo. Nel registro resta come alla prenotazione, cioè una richiesta fatta che
  il tetto del giorno conta. È lo stesso che succedeva già se PampAI moriva a metà di una chat. I consumi di una chat hanno la loro
  riga, scritta una volta sola.

**Note che restano, una riga ciascuna:**
- **N1:** segno scritto, foto mai partita e saldo non scritto danno un consumo «Addebito da verificare» di troppo. Servono due guasti insieme.
- **N2:** lo zero letto dalla ricevuta non controlla servizio e modello: li confronta la tappa 3 prima di `editing`.
- **N3:** se il conto di un 429 non si scrive, l'attesa si perde con lui e l'app legge `failed`. Anche il costo detto dal servizio accanto
  a una foto consegnata si perde col conto, e il consumo è `incerto`.
- **N4:** una scelta tolta fra l'ultimo veto e il primo byte spende col modello accettato.
- **N7:** le attese dette alle app da `PampaiAssistTranscriber` e `PampaiLongTranscriber` non passano dal registro e non hanno un massimo.
- **N8:** `daRinnovare` si riempie anche quando la chiave non si legge, e lì rinnovare non serve: la tappa 3 non deve riprovare a oltranza.
- **Visto in più, non toccato:** un aggiornamento automatico che ha già salvato una data lontana nel suo programma la aspetta tutta. Da
  un limite del servizio non ne nascono più.

## Dopo il terzo critico

Per il [terzo critico](revisioni/F27a-verifica3-opus.md) la differenza **regge**. Ha chiesto quattro correzioni, tutte fatte. Le cinque
prove nuove le ho viste cadere prima. Poi ho corretto anche le letture del pianificatore, più sotto.

| Punto | Adesso | Prova caduta prima |
|---|---|---|
| **A1** due pulizie insieme all'avvio | Il recupero toglie le righe che ci sono ancora, ignora quelle già sparite e rifiuta sempre le **vive** | `recoveryIgnoresRowsAlreadyGone` |
| **A1** una chat che finisce sembrava abbandonata | L'ID e la riga vanno via insieme, sotto lo stesso blocco | `endingChatNeverLooksAbandoned` |
| **A1** pulizia dell'avvio che non riesce | `ResearchScheduler` parte lo stesso e rilancia solo l'annullamento. La riga rimasta la toglie `hasForeground()` | `failedStartupCleanupNeverEscapes` |
| **A2** tabella dei risultati | Corrette due righe e aggiunte quelle che mancavano, qui sotto | — |
| **N7** frase del servizio nei consumi | Si salva solo il tipo dell'errore, per esempio «errore del servizio (503)» | `speechUsageKeepsOnlyErrorKind`, `errorsKeepOnlyTheirKind` |
| **N8** prova che dimostrava meno | `unsavedChatAnswerStaysReadable` usa la transazione vera di Room e controlla che il salvataggio fallito sia tornato indietro tutto | — |

**A1 in corsa vera.** Con una prova temporanea, poi tolta, ho fatto correre 1.500 volte lettura, recupero, `hasForeground()` e fine di una chat:
nessun errore e nessuna riga viva scambiata per abbandonata. Col vecchio `require` gli errori erano 36, con l'ID tolto prima del blocco le
righe scambiate erano 489.

**N7, gli altri punti.** La stessa frase finiva nei consumi anche per le **chat** e per la **descrizione di una foto**
(`UsageRepository.describe`). Era voluto dal 30 settembre (`d5ea08cb`), ma oggi nessuna pagina la mostra: gli errori si contano soltanto. Il
motivo detto dal servizio resta nei «Dettagli» della risposta fallita, che non ho toccato. Le righe già scritte tengono la frase finché non
scadono, dopo 90 giorni. Consumi delle altre app, correzioni, foto e ricordi salvavano già solo il tipo.

**Altri lavori lanciati all'avvio in `applicationScope`.** Li ho guardati tutti. Dove un errore poteva uscire, adesso non esce più.

| Lavoro | Prima | Adesso |
|---|---|---|
| **`ResearchScheduler.start`**, lettura di aree, piani, tetti, permessi ed esclusioni | Un errore usciva e poteva chiudere l'app, anche dopo l'avvio. C'era già prima di questo ramo | L'app resta aperta e si riprova, vedi sotto · `failedReadRestartsWhenItPasses`, `lastingReadFaultWaitsAndSendsNothing` |
| Creazione di `ResearchScheduler` e dell'ospite di `TranscribeWorker` | Un errore di costruzione usciva | Resta nel registro il tipo dell'errore e il resto dell'avvio va avanti. Chi li chiede dopo riprova a costruirli, il pianificatore si riaccende al prossimo avvio. **Letto, senza una prova**: servirebbe un grafo di Hilt che fallisce |
| Avvio dei dati, pulizie dei file, modelli, ricerca, configurazione remota, cataloghi | L'errore era già preso | Uguale. Letto |

**Il pianificatore quando una lettura non riesce.**
- Aspetta 30 secondi, poi il doppio ogni volta, al massimo mezz'ora. Dopo un giro riuscito riparte da 30 secondi. Vale anche se a fallire è il
  riesame delle aree, che prima restava fermo fino al cambiamento dopo.
- Nel registro di Android va solo il tipo dell'errore: il messaggio può ripetere quello che si leggeva.
- Esce solo l'annullamento del pianificatore stesso. Quello di un lavoro di Android annullato è un guasto come gli altri, e prima lo
  spegneva in silenzio · `onlyItsOwnCancellationStopsScheduler`.
- **Nessuna ricerca automatica parte finché non si legge tutto.** Un lavoro già in coda può partire da WorkManager per conto suo: adesso
  rilegge aree, piani, tetti, permessi ed esclusioni prima di tutto il resto. Se una lettura fallisce non prenota e non invia, e WorkManager
  lo rimanda con attese sempre più lunghe. Prima guardava solo il piano della sua area, e un guasto lì fermava l'area finché non si
  cambiavano le scelte.
- **Effetto da sapere:** un solo piano illeggibile ferma le ricerche automatiche di **tutte** le aree. È voluto, in dubbio non si spende.
- **Resta com'era:** un guasto di Room che arriva dopo quelle letture, a ricerca cominciata, sospende l'area finché non si cambiano le
  scelte. Lì un invio può essere già partito, e non si ripete da solo.

**Decisioni dell'orchestratore.**
- **Turni riservati:** la risposta non si mostra senza il salvataggio che ricontrolla il permesso. La regola resta.
- **Telefono bloccato (N3):** resta come oggi. La regola vale per dati del Profilo, ricerca nelle fonti e ricordi con una fonte. Una domanda da
  bloccato scorreva già a schermo. Il commento in `AssistantEngine` ora lo dice.
- **In un lavoretto a parte, dopo l'unione della `.6d`:** la domanda dopo che non conosce la risposta tenuta (N1), «Riprova» che paga un'altra
  volta senza dirlo (N2), il nuovo tentativo del **salvataggio**, mai dell'invio, per turni riservati e ricerche, e «Riprova» di una ricerca
  rimasta `RUNNING`. Qui non sono toccati.
- **Accettate:** N4, N5 e N6.
- **Consumi:** la frase del servizio resta fuori anche per le chat. Le righe vecchie scadono da sole.
- **Letture del pianificatore:** corrette in questo ramo, così il critico guarda tutto insieme.

**Cose note, accettate:**
- **N4:** se l'orologio va indietro per un momento, un'attesa vera si accorcia. Costa un 429 in più, che non si paga.
- **N5:** se la riga dei consumi di una chat non si scrive, manca per sempre. Il registro la richiesta ce l'ha, quindi il tetto del giorno non
  cambia: manca solo il costo nella pagina Consumi. Per le foto la riga si ricrea.
- **N6:** se una fonte viene revocata e nello stesso momento Room non scrive, l'errore esce da `AssistantEngine.execute` (nel ramo
  `TurnPrivacyInvalidated` la chiusura del turno non è protetta). Lo prende il servizio, ma lo stato «fallito» non arriva. Nessun testo esce.
  Servono due guasti insieme, e c'era già.

## Risultati arrivati e nostri errori di scrittura

Una passata sola su tutti i punti dove, dopo una risposta pagata o arrivata, scriviamo noi: consumi, saldi, ricevute e salvataggi.
Ho corretto solo dove si perdeva qualcosa che si vede o si paga. Le tre correzioni nuove hanno una prova vista cadere prima.
Le righe segnate **[3]** le ha corrette o aggiunte il terzo critico.

| Punto | Se la scrittura fallisce | Esito |
|---|---|---|
| **Correzioni per Notes** | Notes riceveva `failed` al posto della correzione, o dell'errore vero del servizio. Adesso si perde solo la riga dei consumi, quindi quella spesa manca anche dal totale che Notes legge | **corretto qui** · `correctionSurvivesUnwrittenUsage` |
| **Chat, salvataggio finale** | La risposta spariva dallo schermo e dal disco. Adesso il testo resta, con sotto «Qualcosa è andato storto», e se Room scrive ancora si salva nel turno fallito | **corretto qui** · `unsavedChatAnswerStaysReadable` |
| **Chat, testo a metà** (ogni 300 ms) | L'errore fermava la risposta mentre arrivava. Adesso si va avanti e la risposta si salva intera | **corretto qui** · `unwrittenPartialDoesNotStopAnswer` |
| **Riassunto** della chat | Si salva insieme alla risposta, quindi vale la riga del salvataggio finale. Il riassunto si rifà alla domanda dopo | **corretto qui**, con la chat |
| **Trascrizione lunga** | Il processo tiene il pezzo e ripete la scrittura, mai l'invio. Se PampAI muore prima, il pezzo è `incerto` e decide l'utente | regge · `paidPieceSurvivesUnwrittenSave`, nuova |
| **Immagini**: foto per le app, descrizione di una foto | Corrette nei giri prima: la foto o la descrizione arriva | regge |
| **Dettatura, voce e domande delle altre app**: saldo e consumi | Corretti nei giri prima, o scritti a parte | regge |
| **Titolo** | La risposta non c'entra. Il titolo si richiede alla domanda dopo | regge |
| **Ricordi** | La risposta non c'entra. I ricordi di quel turno si perdono | regge |
| **Chat dei file e di testo delle altre app** | Il testo è già arrivato a pezzi. Poi si dice che il turno non è salvato: è la regola L6 della `.4b` | regge |
| **Cronologia «Dalle app»** | Si scrive a parte, si perde solo la voce | regge |
| **Ricevute degli strumenti** | Il turno si ferma e l'azione resta «esito non verificato». Non si ripete da sola: è la regola che c'era | regge |
| **Ricerca nelle fonti**, risposta nella chat | Il risultato è già nel lavoro: «Riprova» lo rilegge senza pagare. Nelle chat temporanee no, lì si perde | regge, tranne le temporanee |
| **Ricerca nelle fonti**, passo finale del lavoro **[3]** | La sintesi pagata si perde e il lavoro resta `RUNNING`. «Riprova» **non funziona più**, nemmeno dopo un'ora (`RETRY_FENCED`), quindi non paga. Per avere la risposta bisogna rifare la domanda, e quella si paga | **resta**, lavoretto a parte |
| **Chat coi dati del Profilo o con un ricordo che ha una fonte** **[3]** | La risposta si perde e non si mostra. Un ricordo «sempre presente» con una fonte può stare in molte domande normali | **resta per regola** · `unsavedPrivateAnswerStaysHidden` |
| **Turni riservati, controllo del permesso in rete** **[3]** | Dopo la risposta, e prima di salvare, il permesso si rinnova **in rete** (`TurnPrivacy.check`, `ResearchAcceptance.check`). Se l'app della fonte non risponde, la risposta pagata si perde **anche col disco sano** | **resta per regola**, c'era già |
| **Ricerca web dentro una chat** (`cerca_web`) **[3]** | Il risultato pagato vive nel turno. Se il turno si ferma, «Riprova» lo paga di nuovo | resta, c'era già |
| **Riga dell'invio** (`recordDispatch`) **[3]** | Si scrive prima della partenza: se fallisce non parte niente | regge |
| **Voce cloud** **[3]** | L'audio si sente, il consumo si scrive a parte | regge |
| **Attesa dopo una risposta riuscita** **[3]** | Se le richieste sono finite e il saldo non si scrive, si perde anche l'attesa: un 429 in più, che non si paga | resta, innocuo |

**I turni riservati.** Ricerca nelle fonti, dati del Profilo e ricordi con una fonte si mostrano solo a salvataggio fatto, perché è in quel
momento che si ricontrolla il permesso sui dati. Deciso: **la regola resta**.

**Cosa cambia per chi usa l'app:** nelle chat normali, solo con il disco che non scrive. La frase d'errore è la stessa di prima; in più, sopra,
c'è il testo arrivato. Per i turni riservati questo ramo non cambia niente: possono perdere la risposta anche col disco sano, come prima.

## Cosa c'è

**Tappa 1.**
- **Room v18.** Due tabelle nuove e una colonna, migrazione automatica 17 → 18, tutte aggiunte:
  - `assist_image_edit_receipts`: i 22 campi della ricevuta dell'engine più `dispatchAtMillis`, con indice unico su app e
    operazione;
  - `assist_image_edit_policy`: `perDay`, `consentRevision`, `revoking`;
  - `usage_events.costSource`, nullo per tutti i consumi di prima.

  41 tabelle, `identityHash` `3f36939344c25bc13a473049e423faa6`. `17.json` è identico. La copia `pampai.db.v17-backup` segue
  la strada esistente.
- **`RicevuteFoto`**, il deposito che il ponte userà. `accepted`, `scheduled` ed `editing` **lanciano** se la ricevuta è
  chiusa, se manca il passo prima, se l'app si sta revocando o se i conti non sono in pari. `done`, `failed` e `released`
  fuori ordine si ignorano.
- **`RegoleFoto`**: tetto per app, e revoca in due tempi. Se PampAI muore a metà, la porta resta chiusa.
- **Riconciliazione** come passo dell'avvio dei dati (ordine 40), prima che l'ospite possa nascere. Se fallisce l'app si apre
  lo stesso e restano ferme solo le foto.

**Tappa 2.**
- **`PampaiSettings.photoEdit`**: servizio, ID e revisione scritti insieme. Nessuna scelta automatica.
- **`ModelliFoto`**: l'unico posto che dice se si può, con quale modello e a che prezzo. `stato()` per le capacità, `piano()`
  per l'accettazione, `controlla()` subito prima di `editing`. Solo dati locali.
- **`RuntimeBudgetCoordinator.photo`**: una prenotazione (`foto/<chiave della ricevuta>`), un trasporto, un saldo. Quota
  `foto/<servizio>/<modello>`, tetto giornaliero di tutti. `BudgetLedger.reserve` non è cambiato.
- **`InvioFoto.invia(piano, foto)`**: fa il solo invio e chiude il conto. Non usa i tipi interni del ponte. Gli errori escono
  come `AiAssistException` con un codice, senza causa e senza testi.
- **Listino delle foto** in `CostTable`, per modello e misura, con la data. C'è **una sola voce verificata**:
  `gemini-3.1-flash-lite-image` a 1K. Tutti gli altri modelli hanno prezzo ignoto.

**Costo scritto nei consumi.** Nell'ordine: detto dal servizio, se è credibile e maggiore di zero (`dichiarato`), gratuito provato
(0, `gratuito`), senza risposta certa (vuoto, `incerto`), riuscito con prezzo a listino (`stimato`), altrimenti vuoto (`ignoto`).
Uno zero si scrive solo se il modello è provato gratuito, anche quando lo zero lo dice il servizio.

## Che cosa succede se muore il processo qui

| Dove muore | Cosa resta su disco | Al riavvio | Altro invio |
|---|---|---|---|
| Ricevuta `accepted` o `scheduled` | Nessuna prenotazione | Niente consumi. Il ponte chiude `interrupted`, senza spesa | Mai |
| `editing` scritto, prima di prenotare | Nessuna prenotazione, `spent=true` | Niente consumi. Il ponte R38 dice «forse speso»: è prudente, la R39 lo corregge | Mai |
| **Dopo la prenotazione, prima del segno** | Prenotazione aperta, nessuna ora di partenza | Si libera a zero, il posto del giorno torna, nessun consumo | Mai |
| **Dopo il segno, prima del primo byte** | Prenotazione aperta con l'ora di partenza | Vale come forse partita: un consumo `incerto` senza costo, posto occupato | Mai |
| **Invio in corso, o risposta arrivata e non saldata** | Uguale a sopra | Uguale a sopra. La foto, se c'era, è persa | Mai |
| **Saldo o liberazione non scritti, processo vivo** | Prenotazione aperta. Una foto arrivata si consegna lo stesso | Non serve: si chiude alla prossima domanda sullo stato, quando Room risponde. Intanto le foto sono ferme | Mai |
| **Durante il saldo** | Una sola transazione: tutto o niente | Uguale alla riga sopra o a quella sotto, mai a metà | Mai |
| **Dopo il saldo, prima di `done`** | Saldo e consumo scritti | Non si riscrive niente. Il ponte chiude `interrupted` con spesa | Mai |
| Durante la riconciliazione | Una transazione, si annulla intera | Si rifà. Due riavvii danno lo stesso conto di uno | Mai |
| Durante una revoca | `revoking=1` | Nessuna ricevuta avanza finché `finisciRevoca` non riesce | Mai |

`mortePuntoPerPunto` copia i file del database mentre l'invio vive e riapre la copia come un processo nuovo. Copre quattro
punti: prima di prenotare, dopo la prenotazione, a richiesta arrivata al servizio, dopo il saldo. La riga «dopo il segno, prima
del primo byte» ha su disco gli stessi dati dell'invio in corso. Revoca e riconciliazione ripetuta hanno prove loro. Non è
provato lo spegnimento improvviso del telefono: l'ultima scrittura di Room può perdersi, e una modifica partita può risultare
mai partita. Anche allora non riparte.

«Mai» vale per due motivi diversi. Dopo la prenotazione la stessa ricevuta la ferma il registro, anche dopo un riavvio. Prima della
prenotazione la ferma il piano, che si usa una volta e muore col processo.

## Prove

**Tappa 1, 11 prove** (le 8 del brief e 3 in più): `Migration17To18Test` (4) e `RicevuteFotoTest` (7). Le tre in più:
`letturaPersaChiudeLeAmmissioni`, `avvioGuastoFermaSoloLeFoto`, `avvioChiudeIContiUnaVolta`.

**Tappa 2, 13 prove** (le 9 del brief e 4 in più): `InvioFotoTest`. Fabbrica, deposito delle chiavi, cataloghi e client Gemini e
OpenRouter sono **quelli veri dell'engine**, con le connessioni portate su un server locale. Le quattro in più:
`cambioAncheTornatoFermaIlPiano`, `saldoNonScrittoNonRiparte`, `tempoScadutoNonEAnnullamento`, `mortePuntoPerPunto`.

**Dopo il critico, altre 17 prove:** `ProtezioniFotoTest` (14), due in `RicevuteFotoTest` (`gratuitaInterrottaCostaZero`,
`avvioTuttoONiente`), una in `SharedCooldownTest` per le chat. In più nuovi controlli dentro prove che c'erano già.

**Dopo le due aggiunte e il secondo critico, altre 15:** 4 in `ProtezioniFotoTest`, 6 in `ArrivedAnswerTest` (nuova), 3 in
`SharedCooldownTest`, 2 in `ResearchSchedulerTest`. Ho spento 14 protezioni nuove una alla volta: ognuna fa cadere almeno una prova.

**Dopo la passata sui risultati arrivati, altre 5:** 3 in `ArrivedAnswerTest`, una in `NotesCorrectionTest`, una in
`TranscribeDurableTest`. Tre sono cadute sul codice di prima. Le altre due, trascrizione lunga e turno riservato, erano già verdi e
fissano quello che deve restare così. Ho spento cinque pezzi uno alla volta, compreso quello che tiene nascosto il turno riservato:
ognuno fa cadere la sua prova.

**Dopo il terzo critico, altre 8:** 2 in `ArrivedAnswerTest`, 4 in `ResearchSchedulerTest`, una in `VisionUsageTest`, una in `FreeOnlyTest`.
Tutte rosse sul codice di prima. Ho spento 16 pezzi uno alla volta e ogni volta è caduta la prova giusta. Due di questi sono i guasti di N8
che prima la prova non distingueva.

**Cadono senza il codice?** Questa è la tabella del primo giro, coi pezzi principali. Il giro completo è in «Dopo il primo critico».

| Pezzo tolto | Cade |
|---|---|
| ID stabile della prenotazione | `geminiEOpenRouterUnSoloInvio`, `invioDubbioNonRiparte` e altre 5 |
| Quota propria delle foto | `atteseSeparatePerModelloEChat` |
| Guardia del tetto giornaliero | `chatEFotoUltimaRichiesta` |
| Veto dopo la prenotazione, rilascio, segno della partenza | `annulloFraRiservaEInvio` |
| Controllo del saldo già scritto, del modello fisico | `saldoRipetutoUnConsumo` |
| Consumo nella transazione del saldo | `contoApertoSiChiudeDaVivo`. Prima non cadeva niente: il critico aveva ragione |
| Limiti del Profilo anche scaduti, gratuito dal listino e non dal nome, niente zeri | `prezziIncompletiMaiGratis` |
| Regola della chiave senza fatturazione | `quattroStatiGeminiECambioChiave` |
| Revisione della scelta, selezione persa | `cambioAncheTornatoFermaIlPiano` |
| Categoria dell'errore al posto del testo | `erroriESaldoSenzaTesti` |
| Origine `incerto` | `invioDubbioNonRiparte`, `annulloFraRiservaEInvio` |
| Tempo scaduto distinto dall'annullamento | `tempoScadutoNonEAnnullamento` |
| `put` che lancia, prima chiusura che vince, annullo anticipato | `accettazioneDopoAnnullamentoLancia`, `invioDopoChiusuraORevocaLancia`, `esitoTardivoNonSovrascrive` |
| Potatura che salta i conti aperti, lettura persa, guasto all'avvio | `ricevutaCompletaETermine`, `letturaPersaChiudeLeAmmissioni`, `avvioGuastoFermaSoloLeFoto` |
| Differenza fra partita e mai partita al riavvio | `avvioChiudeIContiUnaVolta`, `mortePuntoPerPunto` |

La prima volta la guardia del tetto giornaliero non faceva cadere niente: ho aggiunto il controllo che mancava.

**Rosso prima.** Le prove di migrazione sono state viste cadere prima del codice. Quelle della **tappa 2 no**: le ho scritte
insieme al codice, e le prove al contrario qui sopra sono il loro controllo.

## Verifica

Ultimo giro completo su `1c231de4`, dopo il terzo critico, con gli XML svuotati e `--rerun --no-build-cache`.

| Controllo | Esito |
|---|---|
| `testDebugUnitTest` dei tre moduli | **2.850 prove, 0 cadute**: `:app` 187, `:core-assistant` 1.752, `:feature-assistant` 911. Sono le 2.842 di prima più 8 |
| `lintDebug` dei tre moduli | `:app` 0 errori, 2 in `:core-assistant`, 5 in `:feature-assistant`: sono i **7 già noti**, che si chiudono con `fix/prova-ritaglio`. **Nei file di questo ramo nessun errore e nessun avviso** |
| `:app:verificaMetodiDexDebug` | Riuscito. Il metodo più grande di PampAI è 12.272 unità su 20.000 |
| `git diff --check`, `engine`, `17.json`, `18.json`, manifest | Puliti e invariati |

Righe di produzione: +70/−35 dopo il terzo critico (da `1f90e005`), +1.354/−82 in tutto da `f901ecc8`.

Non fatti: `:app:assembleProva` (non richiesto per queste due tappe), prove su telefono o tablet, invii veri.

## Scostamenti dal brief e scelte sui punti ambigui

1. **Una foto arrivata durante una revoca** si chiude come `done` già rilasciata, invece di essere ignorata. La spesa si ricorda,
   la copia non si consegna e la ricevuta non resta aperta per sempre.
2. **L'ultimo veto si chiede due volte**, prima e dopo la prenotazione, e non dentro la guardia giornaliera. Dentro avrebbe letto
   impostazioni e chiavi tenendo fermo il tetto di tutte le chat. Ricevuta viva, consenso, limiti del Profilo e prenotazione
   stanno invece nella stessa transazione.
   La revoca la decide il segno della partenza, all'ultimo istante.
3. **Chiave Gemini dichiarata senza fatturazione:** `image_no_model` col motivo «La chiave scelta non ha la fatturazione». Il brief
   dava la frase e non il codice. Ho seguito P-33.
4. **Chiave da verificare, catalogo assente o in attesa:** `not_ready`, perché fra poco potrebbe andare. Con «Solo modelli
   gratuiti» vince `image_free_only`, tranne quando è il catalogo di OpenRouter a mancare o ad aspettare: lì non si sa se costa (R4).
5. **Stessa chiave tolta e rimessa:** se nel mezzo nessuno guarda, il piano resta valido. È la stessa chiave, quindi stesso conto
   e stesso prezzo. Usare l'ora di verifica avrebbe fermato modifiche buone a ogni verifica periodica.
6. **Attesa dopo un limite:** vale la regola della chat, anche senza un 429 se il servizio dice che le richieste sono finite. Al
   massimo 24 ore, per le foto, le chat e la dettatura, sia quando si scrive sia quando si legge.
7. **Stima dopo l'invio:** foto più token d'ingresso. Il testo d'uscita non si somma, perché nei token d'uscita c'è già la foto.
   Prima dell'invio si mostra il prezzo arrotondato al centesimo per eccesso, 0,04 USD.
8. **`ProfiliFotoR38` non contiene i lati in pixel e le proporzioni:** non li ho verificati e non li ho inventati.
9. **Riconciliazione già collegata all'avvio**, perché deve girare prima dell'ospite. Oggi non trova niente.

## Cosa serve alla tappa 3

- Ordine: `modelli.piano()` → `put(accepted)` → `put(scheduled)` → `modelli.controlla(piano)` → `put(editing)` → `invio.invia()`.
  Con la R39 `controlla` va in `prepare`.
- `capabilities` è sincrona e `ModelliFoto.stato()` no: va chiamata fuori dal filo principale.
- **Rinnovo del catalogo (C4), il punto di aggancio.** `ModelliFoto` non va in rete. Quando il no viene solo dal catalogo (manca,
  aspetta, o uno zero ha più di un giorno), `StatoFoto.daRinnovare` dice cosa rinnovare: servizio e `forza`. La tappa 3 lo legge dopo
  `stato()` e chiama `AiKeyVerifier.refreshIfStale(servizio, force = forza)`, uno alla volta e fuori dalla risposta all'app.
  `forza` è vera solo se la data salvata è nel futuro, perché l'engine la crederebbe fresca. Senza questo, in un processo vivo da più
  di un giorno le foto gratuite restano ferme.
- Dopo una lettura fallita non serve richiamare niente: `stato()` ci riprova da sola. `put(accepted)` però lancia finché nessuno
  chiede lo stato, quindi `stato()`, `piano()` o `controlla()` vanno sempre prima.
- Un piano si usa una volta. Se `invia` si ferma, anche prima della rete, la modifica è chiusa: non si richiama con lo stesso piano.
- Il ponte R38 consegna il risultato anche se il deposito lo segna rilasciato: chi revoca deve fermarlo.
- `RegoleFoto`: `cominciaRevoca` prima di salvare il no, `finisciRevoca` dopo la pulizia, `revocheDaFinire` all'avvio.
- `AssistModelApprovalDao.deleteFor` di Notes cancella anche i sì delle foto (`service` che comincia per `foto/`): va messo il
  filtro, come nell'elenco delle impostazioni.
- `FotoDaInviare.conSelezione` va preso da `call.maskMode`, non dalla presenza dei byte della maschera. Coi byte e senza
  selezione dichiarata `invia` rifiuta.
- **Senza rete (N1, obbligatorio).** Il segno della partenza si scrive lo stesso, perché l'engine lo chiede prima di aprire la
  connessione: risulta «Addebito da verificare» e occupa un posto del giorno. La rete si guarda prima di `editing`. È nel brief, con
  la prova `senzaReteNessunaModificaParte`.
- Il prezzo va ricontrollato prima dell'invio pagato del § 10.

## Dove attaccare per primi

1. **Un secondo invio pagato.** Tutto poggia su tre cose: chiave della ricevuta stabile, riga in `aria_attempts` mai cancellata,
   `setFixedLengthStreamingMode` dell'engine che vieta al sistema di ripetere la richiesta.
2. **La finestra fra l'ultimo veto e il primo byte.** Lì la ricevuta e il consenso si ricontrollano, la scelta del modello no:
   un cambio in quei millisecondi spende col modello accettato.
3. **Il saldo che non si scrive.** Se il database fallisce dopo una risposta buona la foto arriva e il conto resta aperto. Va guardato
   che prima della partenza un conto non scritto fermi sempre tutto, e che i consumi restino uno solo.
4. **La riconciliazione a processo vivo.** Gira mentre un altro invio può essere in corso: deve leggere prima i conti aperti e
   chiedere dopo chi è vivo. Al contrario chiuderebbe un invio appena nato.
5. **La regola prudente sui limiti del Profilo.** Anche un limite scaduto blocca le foto, e l'utente deve toglierlo.
