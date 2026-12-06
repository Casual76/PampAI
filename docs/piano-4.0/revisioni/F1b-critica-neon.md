# F12.pampai.1b («L'engine 4.0») — critica indipendente (Neon)

- **Worktree:** `D:\t3-worktrees\pampai\f12-1b` · ramo `f12/1b-engine-4`
- **Intervallo revisionato:** `22467a3..1f03060` (base `main` dopo `.1a` → report `F1b-report.md`; codice su `10928d0`)
- **Artefatti riscontrati:** `D:\pampai-build\f12-1b` (XML JUnit, APK `debug` e `prova`, `mapping.txt` R8, manifest fusi `debug`/`prova`/`release`)
- **Metodo:** verifica statica del diff completo, lettura integrale dei file chiave di PampAI e dell'engine R32 (`610f78c5`), riscontro degli artefatti di build. Nessuna modifica a codice o test, nessuna build lanciata.

## Verdetto: **NON SI UNISCE**

Il lavoro è solido su gran parte dei 12 punti (PA-01, PA-03, correzione `LockedVolume`, punto 7, punto 9, punto 12, struttura di PA-18 e PA-24, rigore del giro rosso 3 e verifica artefatti), ma contiene **1 difetto Grave bloccante** (bypass reale di PA-06 con invio a pagamento verso OpenRouter sulla trascrizione vocale, erroneamente liquidato nel report come «oggi OpenRouter non trascrive») e **6 difetti Medi** su PA-06, PA-04, PA-08, PA-05 e PA-24 che meritano correzione prima dell'unione e prima del giro sull'emulatore.

| ID | Severità | Area | Titolo |
|---|---|---|---|
| **N-01** | **Grave** | PA-06 | Trascrizione vocale (`DualSttEngine`) aggira «Solo modelli gratuiti» verso `OpenRouterProvider.transcribe` (modello a pagamento `openai/whisper-large-v3`) |
| **N-02** | **Medio** | PA-06 | `FreeOnlyStartupStep` non legge `aria_research_plans` (`AreaReadPlan.model` e `helperModel`), `aria_jobs` né `sttModels[OPENROUTER]` |
| **N-03** | **Medio** | PA-06 | `FreeOnlyGuard` non protegge `openRouterFallbacks` a pagamento se «Solo modelli gratuiti» viene acceso a runtime durante un turno o prima di `autoTitle` |
| **N-04** | **Medio** | PA-04 | L'avvio vocale da scorciatoia, tile o reindirizzamento overlay (`PampaiRoot.kt:256-258`) aggira il controllo/richiesta di `RECORD_AUDIO`; stato `micGranted` stantio in `AssistantComposer` |
| **N-05** | **Medio** | PA-08 | `PampaiLanguage.install` su Android 13+ sovrascrive `applicationLocales` con `"it"` anche su telefoni già in italiano (`it-IT`/`it-CH`), contraddicendo il KDoc; nessuna prova Robolectric su API < 33 |
| **N-06** | **Medio** | PA-05 | Scritture concorrenti non serializzate in `AssistantSettingsViewModel.applyModelStyle`, sovrascrittura modelli «Su misura» al re-verify in `saveAndVerify`, e causa del timeout in `ModelStyleWiringTest` |
| **N-07** | **Medio** | PA-24 | `ProvaWrites.offered` riceve il catalogo già normalizzato da `SourceBridgePolicy.catalog` (che azzera `action`/`needsConfirmation` per nuovi tool di `cv`/`fluidify`); `ProvaWrites.writes` non risale `group.parent` |
| **N-08** | **Piccolo** | PA-18 | Discrepanza nel report (`op=on/off`) rispetto alla CLI reale di `CopioneReceiver` (`copione=spento`), piccola finestra di crash su `fakeKeyOurs`, stato con chiave non verificata |
| **N-09** | **Piccolo** | PA-24 / PA-06 | `ConnectedApp.toolCount` conta anche le scritture bloccate in `debug`/`prova`; `FreeOnlyStartupStep` apre `SharedPreferences` nel costruttore `@Inject` sul filo principale |
| **N-10** | **Piccolo** | Punto 9 / Report | Verifica negativa di `PreRouter.kt` e `LockscreenPolicy.kt` non esplicitata nel report; `CopioneState` sotto R8 lasciata «non verificata» nel report |

**Conteggio difetti:** 1 Grave · 6 Medi · 3 Piccoli.

---

## Difetti (ordinati per severità)

### Gravi (bloccanti)

#### N-01 · PA-06: bypass di «Solo modelli gratuiti» sulla trascrizione vocale OpenRouter (`DualSttEngine` → `OpenRouterProvider.transcribe`)
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/voice/DualSttEngine.kt:336-352`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/FreeOnly.kt:98-117`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/OpenRouterProvider.kt:181-204`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/keys/AiSettingsStore.kt:50, 124, 138`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/ProviderFactory.kt:101, 126`
  - `docs/piano-4.0/F1b-report.md:320`
- **Problema:** il report afferma (`F1b-report.md:320`): *«La trascrizione (`transcribe`) non passa dal blocco: oggi OpenRouter non trascrive, ma se lo facesse non sarebbe coperta»*. L'affermazione è **fattualmente falsa**:
  1. `OpenRouterProvider.transcribe` (`OpenRouterProvider.kt:181-204`) **esiste ed è attivo**: codifica il file WAV in base64 e invia `POST https://openrouter.ai/api/v1/audio/transcriptions` con `options.model`.
  2. Il modello STT di serie per OpenRouter è `AiDefaults.OPENROUTER_STT = "openai/whisper-large-v3"` (`AiSettingsStore.kt:50, 124`), un modello **a pagamento** (non `:free`, non `openrouter/free`).
  3. `AiSettings.sttOrder` include `ProviderId.OPENROUTER` di serie (`ProviderId.defaultOrder`, `AiSettingsStore.kt:138`).
  4. L'engine (`AiFreeOnly.limit` e `NoFreeModels`, `ProviderFactory.kt:101, 126`) **non** filtra `sttModel` e **non** blocca `transcribe`.
  5. `DualSttEngine.transcribe` (`DualSttEngine.kt:337-341`) chiama `providers.ordered(ProviderFactory.Kind.STT)` e passa i provider direttamente a `Transcriber { ordered }.transcribe(...)` senza `FreeOnlyGuard`; e comunque `FreeOnlyGuard.Guarded` (`FreeOnly.kt:102-117`) delega `ChatProvider by inner` senza ridefinire `transcribe`.
- **Impatto:** con «Solo modelli gratuiti» acceso, qualunque utente che abbia una chiave OpenRouter verificata (come unico servizio, o come riserva STT quando Groq/Gemini rispondono 429/5xx) e usi la voce in chat o nell'overlay fa partire una **richiesta reale a pagamento** verso OpenRouter, violando direttamente PA-06 («con l'interruttore acceso non deve mai partire una richiesta a pagamento»).
- **Correzione consigliata:** ridefinire `transcribe(audio, mime, options)` in `FreeOnlyGuard.Guarded` bloccando quando `AiFreeOnly.applies(settings(), inner.id)` e `!AiFreeOnly.isFree(options.model, catalogue)` (oppure verificando anche `catalogue?.stt` per modelli STT gratuiti); iniettare `FreeOnlyGuard` in `DualSttEngine` e applicare `.map(freeOnly::wrap)` in `DualSttEngine.kt:337`; aggiungere una prova (rossa prima, verde dopo) in `FreeOnlyTest`.

---

### Medi

#### N-02 · PA-06: `FreeOnlyStartupStep` non ispeziona `aria_research_plans` (`AreaReadPlan.model` / `helperModel`), `aria_jobs` né `sttModels[OPENROUTER]`
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/startup/FreeOnlyStartupStep.kt:27-29, 53, 74-78`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/durable/DurableEntities.kt:21-22, 24-31`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/research/ResearchSetup.kt:17-23`
- **Problema:** il KDoc di `FreeOnlyStartupStep.kt:28` dichiara di controllare *«i modelli della ricerca (`aria_area_models`, il modello di ogni area e il suo aiuto)»*. In realtà la riga 53 legge solo `database.get().durable().allModels()` (`aria_area_models`), la cui entità `AreaModel(area, provider, model)` (`DurableEntities.kt:22`) **non ha colonne per l'aiuto**. Il modello dell'area e il suo aiuto (`helperProvider`/`helperModel`) sono salvati nel DataStore `aria_research_plans` (`AreaReadPlan`, `ResearchSetup.kt:17-23`) e nei job in `aria_jobs` (`ResearchJob`, `DurableEntities.kt:24-31`). Inoltre `settingsModels` (`FreeOnlyStartupStep.kt:74-78`) non controlla `settings.sttModels[ProviderId.OPENROUTER]`.
- **Impatto:** chi aggiorna dalla 1.4.0 con un aiuto ricerca a pagamento su OpenRouter (o un piano salvato in `aria_research_plans` non ancora replicato in `aria_area_models`) si ritrova `model_style_free_only = true` al termine della migrazione D1, e la sua ricerca salvata smette di funzionare.
- **Correzione consigliata:** estendere `researchModels` in `FreeOnlyStartupStep` leggendo anche `aria_research_plans` (`AreaReadPlan.provider`/`model` e `helperProvider`/`helperModel`) e i job attivi (`READY`/`RUNNING`) di `aria_jobs`, più eventuale `sttModels[OPENROUTER]` contro `catalogue?.stt`, con test dedicato in `FreeOnlyStartupStepTest`.

#### N-03 · PA-06: `FreeOnlyGuard` non blocca `openRouterFallbacks` a pagamento se l'interruttore cambia a runtime durante un turno o prima di `autoTitle`
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/FreeOnly.kt:42-47, 98-117`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:494-496, 705`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/ProviderFactory.kt:79, 92`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/OpenRouterProvider.kt:85-87`
- **Problema:** `OpenRouterProvider` riceve `fallbackModels` al momento di `ProviderFactory.create(...)`. Se un turno parte con `freeOnly = false`, modello primario gratuito e `openRouterFallbacks = [modello_a_pagamento]` (per esempio su `override` in `AssistantEngine.kt:705` o su `providers.ordered` in `:711`), e la preferenza `freeOnly` viene accesa a runtime prima del giro successivo dell'orchestratore o prima di `autoTitle` (che gira in asincrono dopo la risposta riusando `ordered` in `AssistantEngine.kt:494-496`), `FreeOnlyGuard.Guarded.check` rilegge `settings()` (`freeOnly = true`), vede che `request.model` è gratuito e `webSearch = false`, e lascia passare la richiesta verso `OpenRouterProvider`, il quale inserisce comunque il fallback a pagamento nel campo JSON `"models"`.
- **Impatto:** oggi attenuato solo per coincidenza dal rifiuto `MODEL_NOT_ALLOWED` di `RuntimeBudgetCoordinator` sui candidati multipli (segnalato nel report per la `.2`), ma diventa un bypass attivo appena le riserve verranno ammesse.
- **Correzione consigliata:** registrare in `FreeOnlyGuard.wrap` (o calcolare da `settings` al momento del `wrap`) se il client è stato costruito con riserve non gratuite e, quando `settings().modelStyle.freeOnly` risulta acceso in `Guarded.check`, bloccare (o richiedere un client filtrato) se erano presenti riserve non gratuite.

#### N-04 · PA-04: avvio vocale da scorciatoia, tile o reindirizzamento overlay aggira `RECORD_AUDIO`; `micGranted` stantio in `AssistantComposer`
- **File e righe:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/PampaiRoot.kt:256-258`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt:494-509`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AssistantComposer.kt:70, 138`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AssistantTexts.kt:39`
- **Problema:**
  1. Quando la chat viene aperta con `EntryRequest.voice = true` (scorciatoia launcher «Chiedi a voce», fallback del Quick Settings tile, `AssistTrampolineActivity`, o tasto di accensione tenuto premuto con PampAI in primo piano via `PampaiSession.kt:188-191`), `PampaiRoot.kt:257` invoca direttamente `chat.startVoice()` senza verificare né chiedere `Manifest.permission.RECORD_AUDIO`. Senza permesso, `DualSttEngine` fallisce e mostra l'errore fuorviante `FailureKind.MICROPHONE` (*«Il microfono non e' disponibile: chiudi l'app che lo sta usando»*, `AssistantTexts.kt:39`) invece di chiedere il permesso o mostrare `Microphone.DENIED`.
  2. In `AssistantComposer.kt:70, 138`, `val micGranted = context.checkSelfPermission(...)` è letto in fase di composizione anziché dentro `onClick`: se l'utente concede o revoca il permesso dalle impostazioni di sistema tornando alla chat senza ricomposizione del composer, il tocco legge un valore stantio.
- **Correzione consigliata:** in `PampaiRoot.Home` (o `ChatRoute`), usare un `ActivityResultContracts.RequestPermission()` quando `request.voice` arriva senza `Microphone.granted(context)` (con `chat.microphoneDenied()` sul «no»); in `AssistantComposer.kt:138`, valutare `Microphone.granted(context)` al momento del clic.

#### N-05 · PA-08: `PampaiLanguage.install` su Android 13+ sovrascrive `applicationLocales` anche su telefoni già italiani (`it-IT`/`it-CH`); manca prova Robolectric su API < 33
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/language/PampaiLanguage.kt:25, 37-43, 69`
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/ItalianOnEnglishPhoneTest.kt:38`
- **Problema:**
  1. Su Android 13+ su un telefono già in italiano (`it-IT` o `it-CH`, come i dispositivi di Alessio), `manager.applicationLocales` nasce vuoto (`""`, cioè «segui il sistema»). `PampaiLanguage.install` (`PampaiLanguage.kt:41`) controlla `manager.applicationLocales.toLanguageTags() != TAG` (`"" != "it"` → vero) e imposta `manager.applicationLocales = LocaleList.forLanguageTags("it")`. Ciò contraddice il KDoc a riga 25 (*«Su un telefono gia' in italiano non cambia niente: la Locale del telefono (it-IT, it-CH) resta quella»*), provoca al primo avvio un IPC verso `LocaleManagerService` con cambio configurazione superfluo e rimuove la regione (`IT`/`CH`) dalla locale dell'app.
  2. Tutte e 6 le prove di `ItalianOnEnglishPhoneTest` girano solo con `@Config(sdk = [35])`: il percorso `< Android 13` (senza `LocaleManager`, basato interamente su `wrap`/`applyTo`/`onConfigurationChanged`) non ha nessuna prova automatizzata (es. `@Config(sdk = [31], qualifiers = "en-rUS")`).
- **Correzione consigliata:** decidere esplicitamente se su telefono già italiano lasciare `applicationLocales` vuoto (allineando il codice al KDoc: impostare `"it"` solo se `!italian(context.resources.configuration)` oppure solo se `applicationLocales` non è già vuoto-su-sistema-italiano / `"it"`) o, se si preferisce fissare `"it"` anche su telefoni italiani per sopravvivere a futuri cambi lingua del sistema, aggiornare KDoc e verificare la perdita di regione; in ogni caso aggiungere almeno una prova Robolectric su `sdk = [31]`.

#### N-06 · PA-05: scritture concorrenti in `AssistantSettingsViewModel.applyModelStyle`, sovrascrittura di «Su misura» al re-verify, e causa del timeout in `ModelStyleWiringTest`
- **File e righe:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsViewModel.kt:107-131`
  - `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/settings/ModelStyleWiringTest.kt:125-128, 169-182`
- **Problema:**
  1. **Corsa in produzione (`AssistantSettingsViewModel.kt:123-130`):** `applyModelStyle` lancia una coroutine non serializzata su `viewModelScope` che esegue fino a 5 `DataStore.edit` separati dentro `AiSettingsStore.applyModelStyle` (`chat`, `deep`, `classifier`, `thinking`, `modelStyle`). Due tocchi ravvicinati (es. «Accurata» poi «Svelta», o cambio stile + interruttore/scelta manuale) si sovrappongono e possono intrecciare le 5 scritture lasciando modelli di uno stile con ragionamento o `modelStyle` di un altro.
  2. **Sovrascrittura «Su misura» al re-verify (`AssistantSettingsViewModel.kt:112-115`):** `AiModelStyleChoice.chosen` resta `true` anche quando l'utente ha personalizzato i modelli a mano in «Su misura» (`FluidAiModelStyle.kt:149-151, 173`). Riprovare la verifica di un servizio già configurato (`saveAndVerify(provider, null)`) soddisfa `choice.chosen == true` e sovrascrive i modelli personalizzati di quel servizio (e il `thinking` globale) col piano dello stile precedente.
  3. **Causa del timeout di 10 s in `ModelStyleWiringTest` (`verde2`):** nella prova `le azioni date all'engine applicano e salvano lo stile` (`ModelStyleWiringTest.kt:169-182`, l'unica fallita in `verde2`), `compose.setContent` **non viene mai chiamato**, ma la prova usa comunque `compose.waitUntil` in un ciclo stretto che alterna `shadowOf(Looper.getMainLooper()).idle()` e `runBlocking { settings.current() }` (contendendo l'accesso al DataStore su `Dispatchers.IO` sotto carico). Portare il timeout da 10 s a 30 s nasconde il busy-wait invece di risolverlo: `applyModelStyle` / `saveModelStyle` restituiscono già un `Job`, oppure la prova può attendere in modo deterministico senza `compose.waitUntil`.
- **Correzione consigliata:** serializzare (es. cancellando il `styleJob` precedente o tramite `Mutex`) `applyModelStyle`/`saveModelStyle` nel ViewModel; in `saveAndVerify` riapplicare lo stile solo quando il servizio non era già verificato (o i modelli di base seguono ancora lo stile); rendere deterministica la prova `le azioni date all'engine applicano e salvano lo stile`.

#### N-07 · PA-24: `ProvaWrites.offered` opera dopo `SourceBridgePolicy.catalog` (che può azzerare `action`/`needsConfirmation` su nuovi tool di `cv`/`fluidify`) e `ProvaWrites.writes` non controlla `group.parent`
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/RemoteCatalogs.kt:115-116, 140-145`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/ProvaWrites.kt:43-48, 55-57`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/SourceBridgePolicy.kt:31-34, 41-47`
- **Problema:**
  1. In `RemoteCatalogs.kt:115-116`, `SourceBridgePolicy.catalog(it, ...)` gira **prima** di `mount(..., gated, ..., variant)`. Per `cv` e `fluidify` (`catalog.domain in writes`), `SourceBridgePolicy.normalized` (`SourceBridgePolicy.kt:43-45`) chiama `actionFor("${catalog.domain}_${tool.name}", tool.action)` che ignora `fallback = tool.action` e imposta `action = false, needsConfirmation = false` su qualunque tool non presente nella lista cablata `SourceBridgePolicy.writes`. Se ClasseViva o Fluidify vere introducono un nuovo tool di scrittura (`action = true`, `needsConfirmation = true`) prima che `SourceBridgePolicy.writes` sia aggiornata, `ProvaWrites.offered(variant, gated)` lo vede come lettura e **lo offre al modello** (in esecuzione viene fermato solo per effetto collaterale da `TurnPrivacy.read` con `SOURCE_SCOPE_REQUIRED_OR_AMBIGUOUS`, non da `ProvaWrites`).
  2. `ProvaWrites.writes` (`ProvaWrites.kt:45`) controlla `action == true` solo sul gruppo immediato (`tool.group`), non sui gruppi antenati (`group.parent`) di una gerarchia remota a tre livelli (`RemoteTools.kt:204`).
- **Correzione consigliata:** passare anche il catalogo grezzo (o unire i flag `action`/`needsConfirmation` pre-normalizzazione) a `ProvaWrites`, e risalire la catena `group.parent` in `ProvaWrites.writes` (con guardia contro eventuali cicli).

---

### Piccoli

#### N-08 · PA-18: discrepanza report/CLI su `CopioneReceiver` (`op=off` non esiste), finestra di crash su `fakeKeyOurs`, chiave non verificata
- **File e righe:**
  - `app/src/diProva/kotlin/dev/pampa/pampai/prova/CopioneReceiver.kt:74-80, 111-128`
  - `docs/piano-4.0/F1b-report.md:155-156`
- **Problema:**
  1. Il report (`F1b-report.md:155-156`) descrive il broadcast come `extra op = on/off/status, copione`, ma `CopioneReceiver.Command.of` (`CopioneReceiver.kt:74-80`) riconosce solo `--es op status` e `--es copione testo|strumento|errore|spento`. Inviare `--es op off` sull'emulatore fallisce con `"comando ignorato: copione '' sconosciuto"`.
  2. In `CopioneReceiver.on` (`:114-115`), `keys.saveFake(FAKE_PROVIDER)` precede `state.fakeKeyOurs = true`: un crash in mezzo lascia `chiave-finta-del-copione` nello store senza che `spento` la tolga (impostare prima `fakeKeyOurs = true` chiude la finestra, dato che `removeFake` verifica comunque l'uguaglianza esatta con `FAKE_KEY` e non può mai toccare una chiave reale di Alessio).
  3. `keys.states()` controlla `present == true` invece di `verified == true`: se è salvata solo una chiave non verificata, `on` non salva la chiave finta e `ProviderFactory.ordered` resta vuoto (`NO_KEYS`).

#### N-09 · PA-24 / PA-06: `ConnectedApp.toolCount` include le scritture bloccate; `SharedPreferences` aperto nel costruttore `@Inject` di `FreeOnlyStartupStep`
- **File e righe:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/RemoteCatalogs.kt:123`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/startup/FreeOnlyStartupStep.kt:55`
- **Problema:**
  1. `RemoteCatalogs.kt:123` imposta `toolCount = gated?.tools?.size ?: 0` invece del numero effettivamente montato dopo `ProvaWrites.offered(variant, gated)`, mostrando nella UI delle app collegate di `debug`/`prova` anche gli strumenti rimossi.
  2. `FreeOnlyStartupStep.kt:55` invoca `context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)` nel costruttore `@Inject` (eseguito sul filo principale durante l'iniezione di `DataStartup` in `PampaiApplication`), in lieve attrito con la regola «leggero da costruire» di `DataStartup.kt:47-49` (meglio `marks: () -> SharedPreferences` pigro dentro `run()`).

#### N-10 · Punto 9 e chiarezza del report (`PreRouter`/`LockscreenPolicy`, `CopioneState` sotto R8)
- **File e righe:**
  - `docs/piano-4.0/F1b-brief.md:75-77`
  - `docs/piano-4.0/F1b-report.md:133-136, 257-259`
- **Problema:**
  1. Il brief (punto 9) chiedeva di togliere i riferimenti a `modello_avanzato` anche in `PreRouter.kt` e `LockscreenPolicy.kt`. Verificati entrambi integralmente: non contengono alcun riferimento a `modello_avanzato` (solo `PreRouter.Verdict.deep` per partire dal tier profondo, ancora attivo). Conviene annotarlo nel report per chiarezza.
  2. Il report (`:258-259`) segnala `CopioneState` come assente dal mapping di R8 e non verificata: dal riscontro diretto su `D:\pampai-build\f12-1b\app\outputs\mapping\prova\mapping.txt` il campo `dev.pampa.pampai.prova.CopioneState state` resta vivo su `CopioneAi` (`mapping.txt:631222`) e i suoi metodi (`getCopione`, `setCopione`, `save`) sono stati semplicemente messi inline da R8 in `CopioneAi.decorate` (`:329114`) e `CopioneReceiver$Companion.on/off` (`:690653-690657`).

---

## Riscontro per area critica

1. **PA-03 (validazione stretta e involucri `AiTool`):** **OK.**
   - Unico `AskInput` dell'intera app in `AssistantEngine.kt:417-452` (copre chat e overlay; la ricerca non passa dall'orchestratore; titolo e `CercaWebTool` non usano tool): ha `strictToolExecution = true` (`:451`).
   - Comandi rapidi: `AssistantEngine.kt:624` convalida gli argomenti con `ToolArgumentValidator.error(args, tool.parameters)` prima di eseguire lo strumento e, se fallisce, restituisce `null` passando la domanda al modello.
   - Verificati **tutti** gli involucri `AiTool` con delega `by` nel repository: oltre a `LockedVolume` (`LockscreenPolicy.kt:70-82`, ora corretto con `run(args, ctx, execution)`), gli unici altri sono `TracedTool` (`ToolSupport.kt:197-205`) e `guardLegacySourceRead` (`LegacySourceReadGuard.kt:10-15`), ed entrambi ridefiniscono già sia `run(args, ctx)` sia `run(args, ctx, execution)`.
   - `StrictToolExecutionTest` (4 prove) copre chat, overlay, comando rapido non valido e 30 frasi reali contro gli schemi veri del registry; rosse verificate nel giro rosso 3.

2. **PA-06 (D1 «Solo modelli gratuiti»):** **NON OK (1 Grave: N-01; 2 Medi: N-02, N-03).**
   - Percorsi coperti correttamente: chat, stream, overlay, `pinTo` (chip conversazione), «Rigenera con…» (`override`), aiuto immagini (`ModelSelection.kt:116`), ricerca (`ResearchModel.kt:39`), `autoTitle` (eredita `ordered` wrappato), plugin `web` di OpenRouter (`FreeOnly.blocks` blocca `request.webSearch`, `CercaWebTool` cattura `AiError` e ripiega su DuckDuckGo).
   - **Falla bloccante (N-01):** `DualSttEngine` → `OpenRouterProvider.transcribe` non è coperto da `FreeOnlyGuard` (e `Guarded` non intercetta `transcribe`).
   - **Falla D1 (N-02):** `FreeOnlyStartupStep` non legge `aria_research_plans` (dove vivono `AreaReadPlan.model` e `helperModel`), `aria_jobs` né `sttModels[OPENROUTER]`.
   - **Falla runtime (N-03):** `openRouterFallbacks` già inseriti in `OpenRouterProvider` se `freeOnly` viene acceso a runtime durante un turno o prima di `autoTitle`.

3. **PA-08 (lingua italiana):** **PARZIALMENTE OK (1 Medio: N-05).**
   - Coperti: `PampaiApplication` (`attachBaseContext`, `onConfigurationChanged`, `onCreate`), `MainActivity` (`attachBaseContext` con `applyTo` dopo `super` — verificato su `Hilt_MainActivity.java` che Hilt non sovrascrive `attachBaseContext` e non inizializza `Resources` prima di `onCreate`: nessun rischio di ricorsione o `IllegalStateException`), `PampaiSessionService` (passa `this` a `PampaiSession`), `PampaiInteractionService`, `PampaiTileService`, `AssistantForegroundService`, `PampaiNotificationListener`, `PampaiTheme` (`LocalFluidLanguage provides FluidLanguage.Italian`), `locales_config.xml` con `<locale android:name="it" />` collegato nel manifest.
   - `ReminderReceiver` e `BootReceiver` usano stringhe italiane letterali ed ereditano `Locale.getDefault()` impostato da `PampaiApplication.onCreate()`.
   - Restano i due punti di **N-05** (sovrascrittura di `applicationLocales` su telefoni già `it-IT`/`it-CH` in contrasto col KDoc; nessuna prova Robolectric con `sdk < 33`).

4. **PA-24 (scritture spente verso app vere in `debug`/`prova`):** **PARZIALMENTE OK (1 Medio: N-07; 1 Piccolo: N-09).**
   - `BuildConfig.TEST_VARIANT` è `true` in `debug` e `prova`, `false` in `release` (`app/build.gradle:81, 93, 109`), iniettato tramite `VariantModule` in `PampaiVariant`.
   - `AiToolClient.catalog(host)` popola `catalog.packageName` da `PackageManager` (`AiToolClient.kt:64`), quindi un'app vera non può falsificare il proprio pacchetto come `.debug`/`.dev`.
   - Verificati tutti gli altri utilizzatori di `AiToolClient` (`SignedPlaylistReader`, `SignedResearchTransport`, `TurnPrivacy`): usano solo tool di lettura con allowlist cablata.
   - `ProvaWrites` e `PampaiVariant` sono presenti nel `mapping.txt` di `prova` (R8 non li elimina).
   - Resta **N-07** (normalizzazione preventiva in `SourceBridgePolicy.catalog` per nuovi tool di `cv`/`fluidify` + risalita `group.parent`).

5. **PA-18 (`CopioneAi` / `CopioneReceiver` / `ScriptedProvider`):** **OK con piccoli rilievi (N-08, N-10).**
   - Sorgenti in `app/src/diProva/kotlin` montati solo per `debug` e `prova` (`app/build.gradle:144-146`), completamente assenti da `release` (verificato anche nel manifest fuso di `release`).
   - `CopioneReceiver` dichiarato in `debug` e `prova` con `android:exported="true"` e `android:permission="android.permission.DUMP"`, azione `dev.pampa.pampai.debug.COPIONE`.
   - Ordine dei `ProviderDecorator` corretto (`CopioneAi.order = -100` più interno, `FaultInjector.order = 0` esterno).
   - Gestione chiave finta sicura verso le chiavi reali di Alessio (`EngineCopioneKeys.removeFake` controlla l'uguaglianza esatta con `"chiave-finta-del-copione"`, mai stampata nei log).
   - Verificato sotto R8 (`mapping.txt` di `prova`): `CopioneReceiver`, `CopioneAi`, `CopioneEntryPoint`, `ScriptedProvider`, `Copione`, `EngineCopioneKeys` e il campo/metodi inline di `CopioneState` sono tutti presenti e coerenti.
   - Rilievi minori in **N-08** (doc `op=off` errata nel report, ordine di scrittura `fakeKeyOurs`, chiavi non verificate).

6. **PA-04, PA-05, punto 7, punto 9, punto 12:**
   - **PA-04 (`RECORD_AUDIO`):** permesso dichiarato in `app/src/main/AndroidManifest.xml:7` e presente in tutti e tre i manifest fusi; chat (composer) e overlay (`SessionController`) funzionano e sono provati; manca però il controllo sull'ingresso vocale in `PampaiRoot.kt:256-258` (**N-04**).
   - **PA-05 (stili Aria):** `applyModelStyle` e `saveModelStyle` collegati in `AssistantSettingsItems.kt:123-124`; restano la mancata serializzazione delle scritture, il re-verify su «Su misura» e il busy-wait di `ModelStyleWiringTest` (**N-06**).
   - **Punto 7 (deprecati + velo barra di navigazione):** **OK.** Nessun uso residuo di `ShieldDeadZone`, `FluidHeroMotif` o `motif =` in tutto il codice; `NavigationBarScrim.kt` rispecchia `GalleryActivity.kt:133-141` (`minSdk = 29`, quindi `isNavigationBarContrastEnforced` sempre disponibile) ed è provato in `NavigationBarScrimTest`.
   - **Punto 9 (`modello_avanzato`):** **OK.** Tolta la riga da `PromptBuilder.kt`, aggiornati `AssistantEngine.kt:459, 881` (`deepOffered = false`) e `ContextMeter.kt`, verificata l'assenza di riferimenti in `PreRouter.kt` e `LockscreenPolicy.kt` (**N-10**).
   - **Punto 12 (`KeysImportReceiver op=status`):** **OK.** Risponde solo `presente`/`assente` da `keys.currentStates()` senza mai decifrare o loggare valori, cancella sempre `keys-import.json`, mantiene intatta la protezione B4 (`activeVerifications`) e resta confinato in `app/src/debug` (assente da `prova` e `release`).

7. **Qualità delle prove e riscontro artefatti in `D:\pampai-build\f12-1b`:** **OK (salvo la fragilità di `ModelStyleWiringTest` in N-06 e le lacune di copertura N-01/N-02/N-04/N-05).**
   - **XML JUnit (`test-results/testDebugUnitTest`):**
     - `core-assistant`: 76 classi, **490** prove, 0 fallite, 0 errori, 0 saltate (20:30:29).
     - `feature-assistant`: 23 classi, **104** prove, 0 fallite, 0 errori, 0 saltate (20:31:04).
     - `app`: 9 classi, **63** prove, 0 fallite, 0 errori, 0 saltate (20:29:21).
     - Totale verificato: **657 prove verdi, 0 fallite, 0 saltate** (corrisponde al report).
   - **Prove rosse:** verificate sul diff `7cc6c4c..10928d0`; le difese erano effettivamente spente in `7cc6c4c`, e l'onesta correzione nel giro rosso 3 (`QuietResearch`, `budgets.foreground`, main looper) è coerente col codice.
   - **APK `debug` e `prova`:**
     - `app-debug.apk`: 122.224.310 byte, SHA-256 `516cdc8c5b46db486198801e3035d351d67c003768c134751444a955290092dd`, `apksigner verify` OK (v3, 1 firmatario, nessun `Android Debug`), `dev.pampa.pampai.debug`, `versionCode=11`, `versionName=1.4.0`, `RECORD_AUDIO` presente.
     - `app-prova.apk`: 17.230.320 byte, SHA-256 `6c21e5d088b7c025585d19972c29917984e664026b1e8198061b17212db258e7`, `apksigner verify` OK (stesso certificato di `debug`, nessun `Android Debug`), `dev.pampa.pampai.debug`, `versionCode=11`, `versionName=1.4.0-prova`, `RECORD_AUDIO` presente.
   - **Manifest fusi e R8 (`mapping.txt`):**
     - `debug`: `RECORD_AUDIO`, `localeConfig`, `CopioneReceiver` (`DUMP`), `KeysImportReceiver`, `FaultReceiver`.
     - `prova`: `RECORD_AUDIO`, `localeConfig`, `CopioneReceiver` (`DUMP`); **assenti** `KeysImportReceiver` e `FaultReceiver` sia dal manifest sia dal `mapping.txt` (`0` occorrenze).
     - `release`: `pkg=dev.pampa.pampai`, `RECORD_AUDIO`, `localeConfig`; **assenti** `CopioneReceiver`, `KeysImportReceiver`, `FaultReceiver`.
   - **Integrità repo:** `engine/` pulito al commit R32 `610f78c5cb09c16f31b7b37354e10be2e1ff4a08`, `engine.properties` e `settings.gradle` allineati (9 moduli + `engine-vault` + `engine.commit`), Robolectric `4.17` in tutti e tre i moduli, Room fermo alla versione `7` (`PAMPAI_DB_VERSION = 7`, ultimo schema `7.json`), nessun file di codice toccato fuori scopo oltre a quanto documentato nel report.
