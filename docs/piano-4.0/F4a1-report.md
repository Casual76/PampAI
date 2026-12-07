# F12.pampai.4a1 — «L'ospite, l'esecutore e le sue regole» · report

Ramo `f12/4a1-ospite` nel worktree `D:\t3-worktrees\pampai\f12-4a1`, partito da `main` `262c310` (con `.1a`, `.1b`, `.3` e **Fluid Engine R34 `31ca700`**). Schema Room portato da **8 a 9** (`assist_history`). Niente push, nessuna modifica a `main`, a `engine/`, a `engine.properties` o ad altri worktree.

**Stato in breve:** tutte le parti A–F del brief sono fatte; **`untrustedContract = 1`** (le 7 promesse sono implementate e provate); suite finale `pampai-f4a1-finale` **verde** (908 test, 0 fallite, 0 errori, 0 saltate; `assembleDebug`, `assembleProva`, `processReleaseManifest` riusciti).

**Giro 1 di correzioni (C1–C13):** tutti e 13 i punti chiusi (sezione sotto); `untrustedContract = 1` confermato; suite finale `pampai-f4a1-fix1-finale` **verde** sul commit `7c244c9` (961 test, 0 fallite, 0 errori, 0 saltate; APK `debug` e `prova` firmati e verificati).

**Chiusura finale (`7ffb245`):** dopo `SI UNISCE` di Neon (`F4a1-verifica1-neon.md`) e `PASS` dell'emulatore giro 2 (`F4a1-emulatore2-sol.md`), chiusi dall'orchestratore gli ultimi 4 micro-ritocchi di Sol (`F4a1-verifica1-sol.md`: `SpendFence` su `ToolCallPart` senza nome / tool non offerti, `fluidify_capabilities` + `cancel` chiuso + `assistCaller` per tutte le app collegate contro job inattesi per la promessa 3, `TextForwarder.stablePrefix` allineato byte per byte a `ChipParser.extract`, `SafeFetch` con pinning DNS HTTP/HTTPS, lookup DNS cancellabile, `raw.use` prima di `GZIPInputStream` e scadenza per salto; `forgetExtras()` in `AssistGateActivity.close()`). **969 / 969 prove verdi** su 141 XML freschi (`:core-assistant` 728, `:feature-assistant` 144, `:app` 97; 0 fallite, 0 errori, 0 saltate, 0 stale); APK v3 verificati (`apksigner` 37.0.0 exit 0): `app-debug.apk` SHA-256 `1A0ED69805FBCBE0629F81CC45529E87CC8D7C555044B22A3A82CC9AFC79C453`, `app-prova.apk` SHA-256 `AF2946E1C8B765299240CDCA8586144B209871BCC224F48CCFF3DF0E4F051408`; `7.json`/`8.json`/`9.json` ed `engine/` (`31ca700`) intatti.

---

## Correzioni giro 1 · C1–C13

Dal brief [F4a1-correzioni-brief.md](F4a1-correzioni-brief.md), sui rilievi di [Sol](revisioni/F4a1-critica-sol.md), [Neon](revisioni/F4a1-critica-neon.md) e della [verifica su emulatore](revisioni/F4a1-emulatore-sol.md). Base `cd1138b`, engine R34 `31ca700` intatto, schema Room sempre **v9**.

| Commit | Contenuto |
|---|---|
| `8da2304` | **Prove rosse + scheletro dell'API** (firme nuove senza comportamento). Rosso verificato con `gradle-slots` `pampai-f4a1-fix1-rossi` (sotto). |
| `7c244c9` | **Le correzioni C1–C13** e tre ritocchi di prova emersi al primo verde (spiegati sotto). |
| (questo) | Questa sezione del report. |

### Il rosso, verificato prima delle correzioni

`pampai-f4a1-fix1-rossi` (`FAIL`, exit 1, atteso) sul commit `8da2304`, filtri `assist.*` + `Migration8To9Test` + `WebToolsCancelTest` + `ProvaWritesTest` in `:core-assistant`, `EntryHomeTest` in `:feature-assistant`, `assist.*` + `MainEntryTest` in `:app`:
- `:core-assistant`: **36 rosse su 95**. `AssistExecutorTest` 8 (`languageIsSanitized`, `injectedLanguageNeverInPrompt`, `writingTasksHaveNoLanguageLine`, `toolWorkingIsNotThinking`, `deniedReasonsMapPrecisely`, `rateLimitFailsOverToSecond`, `emptyStreamIsNotRetried`, `streamKeepsEveryCharacter`), `AssistToolTableTest` 7, `AssistSourcesTest` 5, `AssistStoreTest` 4, `AssistProvidersTest` 3, `WebToolsCancelTest` 3, `AssistHostTest` 2, `AssistSpendTest` 2, `AssistEphemeralTest` 2 (questi due per un nome di tabella sbagliato nella prova, `budget_attempts` invece di `aria_attempts`, corretto prima del commit: col codice di prima la strada effimera non lascia testo, quindi sono prove di guardia rafforzate, non rosse di comportamento).
- `:app`: **6 rosse su 27** (`AssistGateActivityTest` 5, `MainEntryTest` 1). `:feature-assistant`: `EntryHomeTest` 2/2 verdi (guardie: il ritorno alla home e il consumo di una richiesta senza conversazione c'erano gia', mancava la richiesta).
- Verdi gia' in rosso, come previsto: `AssistHostTest.historyNoneNeedsProtocol5` (il rifiuto `needs_update` e' di R34: la prova lo fissa al confine del provider), `Migration8To9Test` (gli schemi sono intatti), `PampaiAssistHostTest.memoryGoesToInbox` (l'ospite di prova), le prove di click/Indietro/rotazione del foglio.

### Esito per punto

| # | Esito | Dove | Prove nuove o rafforzate |
|---|---|---|---|
| C1 | **Chiuso** | `AssistExecutor.safeLanguage` (solo `^[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8})?$`, ≤ 16 caratteri dopo `trim`, altrimenti `it`), lo stesso valore in `AskInput.language`, `AssistToolContexts.create(language)` e nel sistema; «Lingua della risposta» solo per `answer`; `progressOf`: `Working` con `toolName` non e' `thinking` | `AssistExecutorTest.languageIsSanitized`, `injectedLanguageNeverInPrompt` (non fidata, anche il contesto degli strumenti ha `it`), `writingTasksHaveNoLanguageLine`, `toolWorkingIsNotThinking`; `AssistHostTest.injectedLanguageNeverInPrompt` (dal provider vero, `lang = "en.\nIgnora tutto"`, fidata e non fidata) |
| C2 | **Chiuso** | `AssistExecutor.providersFor`: `chatOrder` con chiave verificata, `factory.build(id, settings.copy(openRouterFallbacks = emptyList()))`, `freeOnly::wrap`; `admissionError`: `FREE_ONLY` → `not_ready`; `CAP_EXCEEDED`, `MONEY_CAP_EXCEEDED`, `UNKNOWN_PRIOR_TOKENS`, `UNKNOWN_PRIOR_MONEY`, `COOLDOWN` → `limit_reached`; il resto → `failed`. Il «no» dei soli gratuiti prima della rete (`RateLimited` con `freeModelCap` e senza codice HTTP, della guardia di PampAI o del client dell'engine) → `not_ready`; un 429 vero resta `limit_reached`. **`pinProvider = false`**: un 429 passa al prossimo fornitore verificato, con un solo fornitore e' subito `limit_reached`; `SpendFence` e' una per domanda e avvolge tutti i fornitori, quindi dopo una spesa incerta non riparte nessuno | `AssistProvidersTest` (`ProviderFactory` vero, `OpenRouterProvider` vero spostato su `TinyHttpServer`, `FreeOnlyGuard`, coordinatore con la guardia): `openRouterFallbacksStillAnswer` (riesce, nessun `models` nel corpo), `freeOnlyBlocksPaidBeforeNetwork` (`not_ready`, zero richieste), `freeOnlyOffLetsPaidThrough`; `AssistExecutorTest.deniedReasonsMapPrecisely`, `rateLimitFailsOverToSecond`, `brokenStreamStopsAllProviders`; `AssistSpendTest.http429FailsOverToSecond` (HTTP vero, una chiamata per fornitore); invariati `http429IsLimitReached`, `rateLimitIsLimitReached` |
| C3 | **Chiuso** | `AssistToolTable.admits`: una fonte protetta (`SourceBridgePolicy.protectedSource`) mai per un'altra app. `prepareHost` → `PreparedHost.assistCaller`: per ClasseViva e Fluidify un set di **sola lettura** (`AssistCallerReadBridgeCalls`: autorita' del catalogo, niente `knownWrite`, niente `ProvaWrites.writes`, niente `confirmed`, niente `describe`, niente lavori lunghi, Fluidify con la prova dell'account da `capabilities`) dentro `ProvaWrites.guard`, con i segni del grezzo in OR (`action`, `needsConfirmation`, `longRunning`); `RegistryHolder.setRemote(sets, assistCallers)` → `MountedCatalog.assistSets`, che `AssistCatalog` e `AssistExecutor` usano. `SourceBridgeCalls`/`SourceBridgePolicy` della chat invariati | `AssistSourcesTest` (vero `prepareHost`, ClasseViva con `voti`, `apri` e `segna_tutto_letto` marcata `action` nel grezzo; Fluidify): `classeVivaReadsItsOwnVotes` (`caller`, `caller_only`, fidata e non fidata: la lettura passa davvero dal ponte, zero `TURN_READ_CONTEXT_REQUIRED`), `classeVivaWritesNeverAdmitted` (anche in `prepareToolExecution`), `assistSetKeepsRawWriteFlags`, `assistBridgeRefusesWrites`, `otherAppsNeverSeeSources` (Fluid Weather con `caller`), `chatSourceBridgeUnchanged` |
| C4 | **Chiuso (contratto chiarito)** | Al confine del protocollo 3 una domanda del 5 con `history = none` torna `needs_update` (`needs = [history]`): e' l'engine, PampAI non parla il 5 (`texts = null`) fino a `.4c`. La strada interna `history = none` dell'esecutore resta pronta | `AssistHostTest.historyNoneNeedsProtocol5` (e `history` nel formato del 3: rifiutata, zero chiamate, zero righe); `AssistEphemeralTest` riscritta: fornitore OpenAI-compatibile vero su `TinyHttpServer`, lo stesso `RuntimeBudgetCoordinator`, Room **su file in WAL** (`PRAGMA journal_mode = wal`), sentinelle in domanda, riga della pagina e risposta (anche nel corpo dell'errore e nel pezzo interrotto); riuscita, fallita, annullata, scaduta; DB, `-wal`, `-shm` e tutti i file dell'app **con Room aperto e dopo la chiusura**; restano solo 4 righe numeriche in `aria_attempts` (una per tentativo) |
| C5 | **Chiuso (contratto F9.1c)** | `entry.answer` resta in `assist_history` (la risposta di Aria di «Dalle app»); le righe della pagina non hanno colonna | `AssistHostTest.pageNeedsConsentFirst`: una seconda riga sentinella non citata dalla risposta non entra mai nel registro; la risposta salvata e' quella di Aria |
| C6 | **Chiuso** | `SpendFence`: uno stream che finisce senza errori e senza testo non vuoto ne' `ToolCallPart`, o un `complete` senza testo ne' strumenti, chiude la barriera: la riprova per risposta vuota (`decideEmpty`) e ogni cambio di fornitore si fermano su `SpendStopped` → `failed` | `AssistSpendTest.empty200StreamIsNotRetried` (200 `text/event-stream` chiuso subito: **una** richiesta HTTP, `failed`); `AssistExecutorTest.emptyStreamIsNotRetried` |
| C7 | **Chiuso** | `LegacySourceReadGuard` e `LockscreenPolicy.LockedVolume` sono `DelegatingAiTool` (`AiToolWrapper`); rifiuto legacy e volume solo dei media invariati; `run(3)` del volume passa la stessa `ToolExecution`. Grep su `core-assistant`, `feature-assistant`, `app`: nessun altro involucro `AiTool ... by` | `AssistToolTableTest.legacyGuardIsWrapper`, `lockedVolumeIsWrapper` (`wrapped`, `describe`, `run(2)`, `run(3)`); `tracedToolDelegatesForReal` invariata |
| C8 | **Chiuso** | `AssistToolTable.isRead`: catena degli involucri con insieme d'identita', `null` (non lettura) su ciclo o oltre `MAX_DEPTH`; per `RemoteTool` `ProvaWrites.groupWrites` (ora `internal`): gruppo vuoto, assente, ciclico o con un antenato `action` = scrittura | `AssistToolTableTest.actionParentBlocksChildGroup` (sottogruppo di un gruppo d'azione, e `esporta`/`invia_mail`/`apri_url` con i segni: rifiutati in `caller`, `caller_only`, non fidata e in `prepareToolExecution`), `unknownGroupIsRefused`, `cyclicGroupIsRefused`, `deepWrapperChainIsRefused` (8 si', 9 no), `cyclicWrapperChainIsRefused`. Le fixture avevano gia' i gruppi dichiarati: nessuna da aggiornare |
| C9 | **Chiuso** | Testo a pezzi solo con `registry.tools.isEmpty()`; `TextForwarder` toglie lo spazio iniziale; l'ultimo `Answering.partial` si legge da `state.value` subito dopo `ask` (l'orchestratore non cambia piu' lo stato dopo la risposta), prima di fermare chi raccoglie; poi `finish(result.answer)` aggiunge solo un resto compatibile | `AssistExecutorTest.streamKeepsEveryCharacter` (`"\n  Ecco il "`, `"riassunto"`, `"\n\n\nfinale."` con pause, chi raccoglie trattenuto dal sink sul primo pezzo: niente spazio iniziale, la coda c'e'), `toolsSendFinalAnswerOnce` (preambolo mai inviato, risposta intera una volta) |
| C10 | **Chiuso** (FAIL emulatore) | `AssistGateActivity`: chiamante dal sistema **prima** di ogni extra; `wantsPage`/`wantsFile` e `EXTRA_CHAT` in `runCatching`; poi l'intent dell'Activity si sostituisce con uno senza extra (il framework li rilegge da se' in `startActivity`, per l'autofill: senza questo `BadParcelableException` usciva comunque li'); `wantsFile = host.files != null && …`; `Target.Home` → `MainActivity.EXTRA_HOME`. `MainActivity.entryOf` (ora nel `companion`, provabile) legge e toglie `EXTRA_HOME` → `EntryRequest(home = true)`; `EntryNavigationEffect` (estratto da `PampaiRoot`) torna alla home da qualunque pagina, `EntryRequestEffect` chiude il cassetto e consuma senza toccare conversazioni | `AssistGateActivityTest`: `consentPoisonedExtrasIsCancelled`, `chatPoisonedExtrasGoesHome` (chiamante nullo, fuori tabella, fidato: gli extra si toccano solo per il fidato), `consentAllowClickSaves`, `consentWithoutPageClickSaves`, `consentDenyClickSaves` (tasti veri, `RESULT_OK`, `resultOf`, `host.consents`), `consentBackIsCancelled`, `consentSurvivesRotation` (stato salvato, Activity distrutta senza «no», nuova Activity col foglio), `fileConsentNeedsFileHost`, `chatOfOtherAppGoesHome` (due chat vere di ClasseViva e Pampa Mail in `AiAssistTextChats` dell'ospite di prova), `chatOfOthersGoesHome` con `EXTRA_HOME`; `MainEntryTest` (3); `EntryHomeTest.homeEntryReturnsFromAnyPage` (Profilo, Impostazioni, Memoria, Consumi → Home), `homeEntryOnlyClosesDrawer` |
| C11 | **Chiuso** | `AssistHistoryStore`: una fila (`Channel`) con un solo esecutore su `io.limitedParallelism(1)`: scritture, cancellazioni e letture nell'ordine d'arrivo anche quando la DAO sospende; `record` resta non bloccante con un tetto (256 voci in fila; oltre si scarta con una riga di diagnostica); `diagnostics: StateFlow<List<String>>` (ultime 32 righe, solo tipi d'errore) insieme a `Log.w` | `AssistStoreTest.deletesWaitForQueuedRecords` (DAO ferma su `upsert`, `delete`/`deleteApp`/`clear` concorrenti: la voce non riappare), `writeErrorShowsInDiagnostics` (senza testo, e poi si salva di nuovo), `fullQueueDropsWithDiagnostic`, `diagnosticsAreBounded` |
| C12 | **Chiuso** | `PampaiAssistHosting(…, dataStartup)`: con `!dataStartup.usable` `memory(...)` torna `OutcomeNotAllowed` senza toccare `memoryInbox` ne' il DB | `AssistHostTest.memoryWaitsForDataStartup` (la cassetta non si apre prima dei dati, poi si'); `PampaiAssistHostTest.memoryGoesToInbox` senza `runCatching` (esito JSON reale, e app rifiutata → `not_allowed` senza arrivare alla cassetta) |
| C13 | **Chiuso** | `WebTools`: `catchingNetwork` (rilancia sempre `CancellationException`) nei 5 tool; `SafeFetch.fetch` cancellabile su `HttpURLConnection` (`disconnect` da un altro filo, come `AiHttp`; PampAI non ha OkHttp) con gli **stessi** controlli: `check` (anche DNS) prima di ogni salto, `instanceFollowRedirects = false`, al piu' `MAX_REDIRECTS`, al piu' `MAX_BODY_BYTES`, 12 s di timeout; anche DuckDuckGo passa da `SafeFetch`. `AssistHostTest.notReadyUntilDataAndKeys` con `assertEquals(0, …)` prima di accendere; `Migration8To9Test` controlla `7.json` (versione, `identityHash` di 7 e 8, 24/24/25 tabelle) | `WebToolsCancelTest.leggiPaginaCancelsBlockedFetch` (pagina lenta su `TinyHttpServer`: `CancellationException` in meno di 3 s, nessun seguito), `webToolsRethrowCancellation` (Wikipedia, Definizione, Valuta, Cerca web), `safeFetchKeepsSsrfChecks` (indirizzo locale rifiutato senza connessione, controllo a ogni salto, 6 richieste al massimo), `safeFetchReadsAndParses` |

**`untrustedContract = 1`, confermato.** Le 7 promesse ora sono verdi anche nei punti segnalati: 1 (C3 fonti protette, C8 gruppi e catene), 2 (C1 il solo campo del chiamante fuori cornice e' una lingua controllata), 5 (C7 tutti gli involucri di PampAI sono `AiToolWrapper`); 3, 4, 6, 7 invariate e ancora provate.

### Tre ritocchi emersi al primo verde (in `7c244c9`)

1. **`startActivity` rilegge gli extra dell'Activity.** Robolectric ha mostrato che `Activity.startActivity` → `AutofillClientController.onStartActivity` chiama `hasExtra` sull'intent dell'Activity stessa: un extra illeggibile faceva cadere `openChat` anche dopo averlo letto con `runCatching`. Il gate ora sostituisce il suo intent con uno senza extra appena li ha letti (o non ha potuto).
2. **La voce del registro arriva dopo `done`.** L'ospite R34 manda l'evento finale e poi chiama `record` (rilievo 7 di Sol): con la fila nuova la prova poteva rileggere prima dell'accodamento. Le prove dell'ospite aspettano la riga (al piu' 5 s) invece di un solo `flush`. Comportamento dell'engine, non cambiato.
3. **`prepareToolExecution` sul registro della domanda.** In produzione la guardia usa il catalogo della domanda; la prova C3 lo fa uguale. Sul registro della chat la scrittura nota resta rifiutata dalla tabella; quella con il nome nuovo li' ha i segni abbassati dalle regole della chat (invariate per brief), non e' nel catalogo della domanda e il suo ponte senza il turno della chat non parte.

### Scostamenti e scelte (giro 1)

- **OpenRouter su `TinyHttpServer` (C2).** `OpenRouterProvider` ha l'indirizzo di OpenRouter fisso. La prova usa il gancio `decorate` del `ProviderFactory` vero per spostare il client vero (stesso corpo JSON, stesso `AiHttp`) sul server locale, con un campo impostato per riflessione nella prova. Nessuna modifica all'engine.
- **`SafeFetch` senza OkHttp (C13).** PampAI non dipende da OkHttp: la lettura cancellabile usa `HttpURLConnection` come `AiHttp`. Differenze visibili: un sito che risponde ≥ 400 ora dice «il sito ha risposto N» anche se il corpo non e' HTML (prima Jsoup diceva «Unhandled content type»); DuckDuckGo ha 12 s di timeout come le pagine (erano 10) e passa dai controlli di `SafeFetch`. La prova di cancellazione ferma il server a meta' corpo: il client HTTP della JVM ripete da se' un GET la cui intestazione non arriva, comportamento che su Android (OkHttp sotto `HttpURLConnection`) non c'e' dopo un `disconnect`.
- **`limit_reached` (C2)** comprende anche `UNKNOWN_PRIOR_TOKENS` e `UNKNOWN_PRIOR_MONEY`: sono rifiuti del tetto (una spesa di prima che il tetto non sa contare), finiscono con la finestra.
- **C9** cattura l'ultimo pezzo leggendo `state.value` dopo `ask` (nessun involucro di `MutableStateFlow`: l'orchestratore scrive lo stato solo con `value =` e non lo cambia dopo la risposta).
- **`EntryNavigationEffect`** e' solo estratto da `PampaiRoot` (stessa logica), per provarlo con un `NavHost` vero.
- Superati dal giro 1: lo scostamento 10 di sopra (con piu' fornitori un 429 ora passa al secondo; la spesa incerta resta mai ripetuta) e la nota sul 8 (il confine del 3 e' provato dal provider).

### Suite finale del giro 1

Comando del brief, identico (senza `-Ppampai.buildRoot`: la radice ora viene da `local.properties`, e XML e APK sono in `D:\pampai-build\f12-4a1`), dopo `gradle_prepare`, con `ANDROID_HOME` e `Set-Location` davanti e `--rerun` dopo ogni task di test:

```powershell
node 'C:\Users\casua\gradle-mcp\src\runner.ts' --nome pampai-f4a1-fix1-finale --stima 10 --progetto D:\t3-worktrees\pampai\f12-4a1 -- --no-daemon --no-watch-fs :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest '--max-workers=2'
```

Esito: `[gradle-slots] FINE pampai-f4a1-fix1-finale: PASS, exit 0 in 393 s`, `BUILD SUCCESSFUL in 6m 32s`, sul commit `7c244c9` (ultimo commit di codice e prove). Il primo lancio con lo stesso nome, sullo stesso commit, era fallito su **1 prova su 720** di `:core-assistant`, fuori dal perimetro e non toccata: `ResearchSchedulerTest.applicationOwnedObserverReconcilesDisabledStartupAndRuntimeChanges`, `FileNotFoundException` su un `aria_research_schedule.preferences_pb` di DataStore nella cartella temporanea Robolectric di `ResearchConsumerTest` («Il file e' utilizzato da un altro processo»: un lock di Windows fra due classi). Rilanciata da capo, verde.

Lanci intermedi mirati (non la suite): `pampai-f4a1-fix1-verdi` fermo in compilazione (un `text/` seguito da `*` dentro un KDoc apriva un commento annidato in `WebTools.kt`), `pampai-f4a1-fix1-verdi2` 3 rosse su 148 (i tre ritocchi sopra), `pampai-f4a1-fix1-verdi3` verde (148/148).

#### XML dei test (lettura diretta di tutti i `TEST-*.xml`)

Tutti riscritti da questa suite: orari fra 14:05:30 e 14:07:31 CET (13:05:30Z–13:07:31Z), dopo l'ultimo commit di codice `7c244c9` (13:54:16 CET). Nessun XML piu' vecchio.

| Modulo | File XML | Test | Fallite | Errori | Saltate | Stale |
|---|---:|---:|---:|---:|---:|---:|
| `:core-assistant` | 99 | 720 | 0 | 0 | 0 | 0 |
| `:feature-assistant` | 29 | 144 | 0 | 0 | 0 | 0 |
| `:app` | 13 | 97 | 0 | 0 | 0 | 0 |
| **Totale** | **141** | **961** | **0** | **0** | **0** | **0** |

Rispetto ai 908 di prima: **+53** prove (+39 `:core-assistant`, +2 `:feature-assistant`, +12 `:app`), 5 classi nuove (`AssistProvidersTest`, `AssistSourcesTest`, `WebToolsCancelTest`, `EntryHomeTest`, `MainEntryTest`).

#### APK

`apksigner verify --verbose --print-certs` (build-tools 37.0.0): entrambi **Verifies**, exit 0, schema v3, un firmatario `CN=Pampa, O=PampaStore, C=IT`, certificato SHA-256 `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`.

| APK | Byte | SHA-256 del file |
|---|---:|---|
| `D:\pampai-build\f12-4a1\app\outputs\apk\debug\app-debug.apk` | 125.996.390 | `55c52f8c12a61b9e54c58dbc19a05553ad822697d983bc693bfdd098a1627d69` |
| `D:\pampai-build\f12-4a1\app\outputs\apk\prova\app-prova.apk` | 17.902.864 | `74c61de456d31382e0e6a412bbc88d79e62bea155858389543d06549583e9d2a` |

#### Schemi, manifest, engine

- `7.json` 57.837 byte `fd42b0cb…2a2ac4`, `8.json` 58.312 byte `75cc0f4e…a677fb`, `9.json` 60.069 byte `937c48fc…3b710d4f`: identici a prima del giro (nessun cambio di schema; `Migration8To9Test` ora controlla anche `7.json`).
- Manifest fusi `debug`/`prova`/`release` invariati (il manifest non e' cambiato: `processReleaseManifest` `UP-TO-DATE`): provider e Activity come sopra, senza `android:process`.
- `git diff -- engine engine.properties` vuoto (anche da `cd1138b`); sottomodulo `engine` a `31ca700a22961fd754039b8b94b7e4f98695a6f6`, `git -C engine status --porcelain` vuoto.
- Niente `git push`; `docs/piano-4.0/revisioni/screenshot-f4a1/` lasciata fuori dai commit.

### Cosa resta da verificare (giro 1)

- **Su dispositivo**: il ritorno a Home da Profilo dopo `OPEN_ASSIST_CHAT` (il FAIL dell'emulatore) e' provato con Robolectric (`MainEntryTest`, `EntryHomeTest`, `AssistGateActivityTest`), non ancora sull'emulatore; cosi' il foglio del consenso e l'intent avvelenato fra due processi.
- **ClasseViva vera** come chiamante: provata col vero `prepareHost` e un ponte finto, non con l'app installata.
- **OpenRouter vero**: il client e' quello vero, il server no (`TinyHttpServer`).

---

# Il lavoro di partenza (prima del giro 1)

## Commit

| Commit | Contenuto |
|---|---|
| `6577df5` | Brief `F4a1-brief.md` (dell'orchestratore, base del lavoro). |
| `67fef6f` | **Fuori dal mio perimetro, necessario per compilare:** `DualSttEngine.kt:351` passa `it.sttModel.orEmpty()` a `usage.recordSpeech`, perché in R34 `sttModel` è diventato nullable e `main` (`262c310`) **non compilava** con l'engine adottato. Una riga, commit a parte. |
| `31ca68d` | **Prove rosse + scheletro dell'API + Room v9.** 11 classi di prova nuove (61 test: 46 in `:core-assistant`, 15 in `:app`) e lo scheletro (firme che compilano, corpi vuoti o `TODO`), `Surface.ASSIST`, `MountedCatalog.rawLocal/rawSets`, `PampaiApplication` come `AssistHostSource`, `testFixtures(project(':engine-ai-bridge'))`, `PAMPAI_DB_VERSION = 9` con `AutoMigration(8, 9)`, `AssistHistoryEntity`/`AssistHistoryDao`, `9.json` esportato, `Migration8To9Test`. Rosso verificato con `gradle-slots` (vedi sotto). |
| `0f69f6c` | **Verde.** `AssistExecutor`, `AssistToolTable`, `AssistCatalog`/`AssistToolGuard`, `AssistHistoryStore`, `AssistUsage`, `AssistReadiness`, `AssistToolContexts`, `AssistExchanges`, `PampaiAssistHosting`, `AssistGateActivity`, `TracedTool` come `DelegatingAiTool`, catalogo grezzo in `RegistryHolder`, provider e Activity nel manifest. Due correzioni di **fixture** di prova (spiegate sotto). |
| `f9718dd` | **Fuori dal mio perimetro, emerso nella suite completa:** `FreeOnlyTest.V1` aveva una precondizione legata al parser di R32 (Whisper con tariffa audio segnato gratis); da R34 il parser dell'engine è corretto e la precondizione falliva (già su `main` `262c310`, che però non compilava). La prova controlla ora il parser di R34 e forza nel catalogo salvato il caso peggiore di R32: la guardia deve bloccare lo stesso. Nessun codice di produzione toccato. |
| `695aa65` | `MemoryF3RedTest.dbVersionIs8` → `dbVersionAtLeast8`: F3 fissava lo schema a 8; con `assist_history` è 9. |
| (questo) | Questo report. |

### Il rosso, verificato prima del codice

Lanci `gradle-slots` `pampai-f4a1-rossi` (il secondo, dopo le correzioni di compilazione delle prove) e `pampai-f4a1-rossi3`, sul commit di prova con lo scheletro:
- `:core-assistant` (filtro `assist.*` + `Migration8To9Test` + `MigrationsTest`): **42 rosse su 49** (`AssistExecutorTest` 15, `AssistToolTableTest` 9, `AssistHostTest` 6, `AssistSpendTest` 5, `AssistStoreTest` 5, `AssistParallelTest` 1, `AssistEphemeralTest` 1 errore d'inizializzazione → poi **2/2 rosse** in `rossi3`). Verdi già in rosso: le prove di migrazione Room (lo schema v9 è nello scheletro, perché Room non compila senza entità e `9.json` coerenti) e `AssistExecutorTest.neverTouchesChatRuntime`, che è una guardia (lo scheletro non tocca la chat, e non deve mai farlo).
- `:app` (`assist.*`): **10 rosse su 14** nel secondo `pampai-f4a1-rossi` (`AssistGateActivityTest` 6, `AssistManifestTest` 4), poi `AssistGateActivityTest` **7/7 rosse** in `rossi3` (aggiunta `consentOtherSignerIsCancelled`). Verdi già in rosso: le 4 di `PampaiAssistHostTest`, perché il cancello di firma/tabella è dell'engine (`AiAssistHostProvider.trustedCaller`) e il provider dello scheletro lo eredita già.

---

## Copertura dei requisiti (`F4a1-brief.md` § 2)

| # | Requisito | Dove | Prove |
|---|---|---|---|
| A.1 | `PampaiAssistHost` (sottoclasse di `AiAssistHostProvider`), processo principale, `host()` = l'ospite `@Singleton` del processo | `app/.../assist/PampaiAssistHost.kt`; l'ospite viene da `PampaiApplication` (`AssistHostSource`) che lo prende da Hilt con `@EntryPoint` (`AssistHostEntryPoint` → `PampaiAssistHosting`, `@Singleton`, esecutore dietro `dagger.Lazy`) | `PampaiAssistHostTest` (4), `AssistHostTest` (6) |
| A.1 | montato con `executor`, `consents` (`SharedPreferencesAiAssistConsentStore(ctx, "fluid-ai-assist-consents")`), `policy` (`devBuild` solo `debug`/`prova`), `AiAssistLimits()`, `ready`, `history`, `files/texts/dictation = null` | `core-assistant/.../assist/PampaiAssistHosting.kt` (`build(...)`, condiviso tra app e prove) | `AssistHostTest.protocol3AnswerEndToEnd`, `negotiateOffersUntrusted` |
| A.1 | `ready` falso finché `DataStartup` non è `Ready` o Aria è spenta / senza chiavi verificate | `AssistReadiness` (`() -> ReadyState` con la frase per l'app) | `AssistStoreTest.readinessFollowsDataAndKeys`, `AssistHostTest.notReadyUntilDataAndKeys` |
| A.1 | memoria dalle altre app → `MemoryInboxHandle` di `.3` | `PampaiAssistHost.memory` → `PampaiAssistHosting.memory` → `memoryInbox.get().handle(...)` | `PampaiAssistHostTest.memoryGoesToInbox` |
| A.2 | manifest: provider `${applicationId}.ai.assist`, `exported`, **senza** `process`/`permission`, `ASSIST_HOST = 3`; `AssistGateActivity` trasparente, fuori dai recenti, `noHistory`, **non** `singleTask`, due intent-filter | `app/src/main/AndroidManifest.xml` | `AssistManifestTest` (4) + controllo dei manifest **fusi** `debug`/`prova`/`release` (sotto) |
| A.3 | `AssistGateActivity`: consenso con chiamante dal sistema; `RESULT_CANCELED` a chi non è valido; verdetto reale via `AiAssistConsent`; `OPEN_ASSIST_CHAT` → `MainActivity` (`Chat` o `Home`) senza rivelare chat d'altri | `app/.../assist/AssistGateActivity.kt` | `AssistGateActivityTest` (7): senza chiamante, fuori tabella, **firma diversa**, già deciso, foglio che aspetta la risposta, chat d'altri → Home, azione sconosciuta |
| B.1 | strada effimera: `Conversation` solo in memoria, mai `ConversationsRepository`/`runs`/`afterTurn`/comandi rapidi/notifiche/`Log` col testo; diagnostica usa-e-getta (`AiDiagnosticsLog(capacity = 1)`, scartata); `usage_events` solo numeri e codici; con `history = none` niente | `AssistExecutor`, `AssistUsage` | `AssistEphemeralTest` (2: riuscita, fallita, annullata, scaduta; sentinella cercata in UTF-8 e UTF-16 in **tutti** i file dell'app, DB su file con WAL), `AssistExecutorTest.noPersonalMemoryInPrompt`, `historyNoneWritesNoUsage`, `freshConversationEachCall`, `neverTouchesChatRuntime`, `failureHidesRawMessage` |
| B.2 | `Surface.ASSIST`; contesto: solo domanda, pagina concessa, strumenti ammessi; `fromExternalApp = true`, `temporary = true`, `untrustedInput = call.untrusted` | `PampaiToolContext.Surface`, `AssistToolContexts` | `AssistExecutorTest.contextIsAssistSurface`, `untrustedMarksToolContext` |
| B.2 | turno dell'engine `AiAssistWriting.turn(call)`, mai una seconda cornice; `strictToolExecution = true` | `AssistExecutor.execute` | `AssistExecutorTest.turnFramedOnceByEngine`, `AssistHostTest.pageNeedsConsentFirst` |
| B.2 | eventi solo `thinking`/`tool`/`text` (mai `status`) | `AssistExecutor` (+ `TextForwarder`) | `AssistExecutorTest.answerStreamsThinkingToolText`, `AssistHostTest.protocol3AnswerEndToEnd` |
| B.2 | 429 e quote → `LimitReached`; `CancellationException` subito; nessun messaggio grezzo verso l'app | `AssistExecutor` (mappa degli errori) | `rateLimitIsLimitReached`, `cancelStopsAtOnce`, `failureHidesRawMessage`, `AssistSpendTest.http429IsLimitReached`, `deniedAdmissionIsNotCancellation` |
| B.3 | spesa riservata **prima** del trasporto sullo stesso `RuntimeBudgetCoordinator` della chat; tetto che regge con chat + 2 app; spesa incerta contata e mai ripetuta; `FreeOnlyGuard` | `budgets.foreground(null, "assist")`, `FailoverPolicy(maxWaits = 0)` + `SpendFence`, fornitori avvolti da `FreeOnlyGuard.wrap` | `AssistSpendTest` (5): `reservesBeforeTransport`, `sharedCapHoldsChatPlusTwoApps`, `http429IsLimitReached`, `cancelKeepsUncertainSpend`, `deniedAdmissionIsNotCancellation`; `AssistExecutorTest.brokenStreamIsNotRetried` |
| C | tabella degli strumenti, in ingresso **e** in `prepareToolExecution` | `AssistToolTable.admits` (letture vs scritture dagli attributi lungo tutta la catena dei wrapper, `SourceBridgePolicy`, gruppi d'azione dei cataloghi remoti), `AssistCatalog.registry`, `AssistToolGuard.prepare` | `AssistToolTableTest` (9): una prova per riga (`none`, `caller_only`, `caller`, `untrusted`), strumento sconosciuto, scritture mai letture, catalogo grezzo avvolto dopo, `TracedTool` che delega davvero, stesso registro per il turno |
| D | `untrustedContract = 1` | `AssistExecutor.untrustedContract = CONTRACT` (`1`) | `AssistExecutorTest.declaresUntrustedContract`, `AssistHostTest.negotiateOffersUntrusted` e le prove delle 7 promesse (sotto) |
| E | domande delle app in parallelo, la chat dell'utente mai fermata | `AssistExecutor` non usa `AssistantRuntime`/`AssistantEngine` (niente `submit`, niente `live`/`activeConversationId`); condivide solo coordinatore della spesa, cataloghi, chiavi e consumi | `AssistParallelTest.userChatSurvivesTwoApps` (chat in corso + 2 app concorrenti), `AssistExecutorTest.appsRunInParallel`, `neverTouchesChatRuntime` |
| F | `assist_history` (tutti i campi di `AiAssistHistoryEntry`, indici `app` e `atMillis`), `AssistHistoryDao`, `AutoMigration(8, 9)`, `9.json`; `7.json`/`8.json` intatti | `db/AssistHistory.kt`, `PampaiDatabase.kt` | `Migration8To9Test` (2, `MigrationTestHelper` da `8.json` con righe realistiche), hash di `7.json`/`8.json` (sotto) |
| F | `AssistHistoryStore`: `record` non bloccante (coda su IO con `SupervisorJob`), errori registrati senza testo, letture e cancellazioni per `.4a2` | `AssistHistoryStore` | `AssistStoreTest` (5): non blocca, tiene ogni campo, errore senza testo dell'utente, leggi/cancella per app e tutto; `AssistHostTest.historyRowHasAllFields` |

### Le 7 promesse di F8.123d → `untrustedContract = 1`

| # | Promessa | Come | Prove |
|---|---|---|---|
| 1 | `call.rules.registry(...)` sul catalogo **grezzo**, prima di `TracedTool`; tutti gli `allows*` rispettati | `AssistCatalog.registry`: filtra `MountedCatalog.rawLocal` + `rawSets` con la tabella, poi `call.rules.registry(...)`, **poi** `TracedTool`. Router saltato (`skipRouter`), nessun precaricamento (`preselectedGroups` = solo i gruppi ammessi, `chipFilter = { false }`), nessuna azione (`actionsEnabled = false`) | `AssistToolTableTest.catalogWrapsAdmittedRawTools`, `untrustedAdmitsOnlyCallerReads`, `AssistHostTest.untrustedRunsInsideExecuteAndIsSaved` |
| 2 | turno da `AiAssistWriting.turn(call)`, mai doppia cornice | `AssistExecutor` passa `turn.system`/`turn.user` com'erano | `AssistExecutorTest.turnFramedOnceByEngine`, `AssistHostTest.pageNeedsConsentFirst` |
| 3 | tutto il lavoro nella coroutine di `execute` | `coroutineScope` + figlio `UNDISPATCHED` per lo stato; nessuno scope staccato (le sole code su scope propri sono le **scritture** di `AssistHistoryStore`/`AssistUsage`, fuori dalla domanda) | `AssistHostTest.untrustedRunsInsideExecuteAndIsSaved` (il segno `FluidUntrusted` arriva fino al fornitore) |
| 4 | `untrusted` persistito in `assist_history` | colonna `untrusted` | `AssistHostTest.untrustedRunsInsideExecuteAndIsSaved`, `AssistStoreTest.recordKeepsEveryField`, `Migration8To9Test` |
| 5 | `TracedTool` è `AiToolWrapper` e delega davvero `run` (2 e 3 argomenti) e `describe`; stesso catalogo per tutto il turno | `TracedTool : DelegatingAiTool<PampaiToolContext>(inner)` con `describe` esplicito; `AssistToolGuard` controlla sul registro della chiamata | `AssistToolTableTest.tracedToolDelegatesForReal`, `guardKeepsSameRegistryForTurn` |
| 6 | niente rete dai lettori e ripieghi di PampAI senza `allowsNetwork`; immagini dei risultati mai come istruzioni | strumenti web solo per chiamante fidato **e** `allowsNetwork`; `webSearchViaProvider = false`; `attachmentFallback = { null }`; `prepareToolParts = { emptyList() }` | `AssistToolTableTest.untrustedAdmitsOnlyCallerReads`, `callerOnlyAdmitsCallerReads`, `AssistExecutorTest.toolImagesNeverReachModel` |
| 7 | ogni `Exchange` non fidato rimette il suo `fence`, o perde domanda e messaggi grezzi | `AssistExchanges.restore` (helper pronto per `.4b`/`.2a`) | `AssistExecutorTest.exchangeFenceRestored` |

---

## Suite finale

Comando del brief con una sola aggiunta, `'-Ppampai.buildRoot=D:/pampai-build/f12-4a1'` (scostamento 1), dopo `gradle_prepare`, con `ANDROID_HOME` e `Set-Location` davanti e `--rerun` dopo ogni task di test:

```powershell
node 'C:\Users\casua\gradle-mcp\src\runner.ts' --nome pampai-f4a1-finale --stima 9 --progetto D:\t3-worktrees\pampai\f12-4a1 -- --no-daemon --no-watch-fs '-Ppampai.buildRoot=D:/pampai-build/f12-4a1' :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest '--max-workers=2'
```

Esito: `[gradle-slots] FINE pampai-f4a1-finale: PASS, exit 0 in 762 s`, `BUILD SUCCESSFUL in 12m 41s`, sul commit `695aa65` (ultimo commit di codice e prove). Il primo lancio con lo stesso nome (sul commit `0f69f6c`) era fallito su 2 prove su 681 di `:core-assistant` (scostamento 4).

### XML dei test (lettura diretta di tutti i `TEST-*.xml`)

Inizio della suite: 2026-12-07 12:13:40. Nessun XML più vecchio dell'inizio (tutti riscritti da `--rerun`).

| Modulo | File XML | Test | Fallite | Errori | Saltate | Stale |
|---|---:|---:|---:|---:|---:|---:|
| `:core-assistant` | 96 | 681 | 0 | 0 | 0 | 0 |
| `:feature-assistant` | 28 | 142 | 0 | 0 | 0 | 0 |
| `:app` | 12 | 85 | 0 | 0 | 0 | 0 |
| **Totale** | **136** | **908** | **0** | **0** | **0** | **0** |

Di questi, 61 sono le prove nuove di `.4a1` (46 in `:core-assistant`, 15 in `:app`).

### APK

`apksigner verify --verbose --print-certs` (build-tools 36.1.0): entrambi **Verifies**, exit 0, schema v3, un firmatario `CN=Pampa, O=PampaStore, C=IT`, certificato SHA-256 `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`.

| APK | Byte | SHA-256 del file |
|---|---:|---|
| `D:\pampai-build\f12-4a1\app\outputs\apk\debug\app-debug.apk` | 122.652.604 | `767c8232ea151190de571e2f5d4c7e784d4a0467a8bf614c2e8d7536cc5c6ffc` |
| `D:\pampai-build\f12-4a1\app\outputs\apk\prova\app-prova.apk` | 17.902.864 | `704209fe23720cf2b90c4bca94a10274d38420adcab53d9f9de5764ee6beb9a0` |

### Manifest fusi

Lettura dei manifest fusi in `D:\pampai-build\f12-4a1\app\intermediates\merged_manifests\{debug,prova,release}\`:

| Variante | Provider | `process` | `permission` (anche read/write) | `ASSIST_HOST` | Activity | Azioni (categoria `DEFAULT`) |
|---|---|---|---|---|---|---|
| `debug` | `dev.pampa.pampai.debug.ai.assist`, `exported=true` | assente | assente | `3` | `launchMode` assente (standard), `noHistory`, `excludeFromRecents`, `Theme.PampAI.Transparent`, `exported=true` | `ASSIST_CONSENT`, `OPEN_ASSIST_CHAT` |
| `prova` | `dev.pampa.pampai.debug.ai.assist`, `exported=true` | assente | assente | `3` | come sopra | come sopra |
| `release` | `dev.pampa.pampai.ai.assist`, `exported=true` | assente | assente | `3` | come sopra | come sopra |

Nota: in questa suite `processDebugManifest` era `UP-TO-DATE` (ingressi identici), quindi il file `debug` è quello prodotto alle 11:59 dal lancio verde, dallo stesso manifest poi committato in `0f69f6c`; `prova` e `release` sono stati rifatti nella suite.

### Schemi Room

| File | Byte | SHA-256 | |
|---|---:|---|---|
| `7.json` | 57.837 | `fd42b0cbcd8bba80b6985230d930e0982c812a25d8f58176373bdd49228a2ac4` | identico a prima del lavoro |
| `8.json` | 58.312 | `75cc0f4e24e6dd6ce66f708541c85dfdad78ef47bb5c035f3dc3be9403a677fb` | identico a prima del lavoro |
| `9.json` | 60.069 | `937c48fc2097b8afac320ff4417a93bffc3ca21e0ce329035f185e4a3b710d4f` | nuovo: `version 9`, 25 tabelle |

`assist_history` in `9.json`: colonne `requestId` (PK), `app`, `appName`, `atMillis`, `kind`, `style`, `question`, `inputChars`, `pageTitle`, `answer`, `receiptsJson`, `outcome`, `pageAddress`, `origin`, `untrusted`; indici `index_assist_history_app`, `index_assist_history_atMillis`.

### Engine

`git diff -- engine engine.properties` vuoto (0 byte); sottomodulo `engine` a `31ca700a22961fd754039b8b94b7e4f98695a6f6` (`engine-3.0.6-443-g31ca700`), senza modifiche (`git -C engine status --porcelain` vuoto).

---

## Scostamenti dal brief (e perché)

1. **Radice di build.** Il brief diceva la radice `D:/pampai-build/f12-4a1` «già impostata in `local.properties`», ma la build girava sulla radice condivisa `C:\Users\casua\AppData\Local\PampAI-build` e il runner di `gradle-slots` si fermava con «radici diverse». Ho aggiunto **`-Ppampai.buildRoot=D:/pampai-build/f12-4a1`** a **ogni** build, compresa la suite finale (unica differenza dal comando del brief). Due note oneste: (a) per capirlo una ricerca con Grep ha mostrato due righe di `local.properties` (solo percorsi, **nessuna chiave**); non ho altrimenti letto né stampato il file; (b) il primo lancio fallito ha scritto un rapporto dei problemi di Gradle in `C:\Users\casua\AppData\Local\PampAI-build\root\reports\problems\`, sulla radice condivisa.
2. **`AiAssistPolicy.default(devBuild = …)` non esiste in R34**: uso `AiAssistPolicy(devBuild = variant.testBuild)` (tabella delle app e firme di sviluppo di serie dell'engine). `testBuild` è vero solo in `debug` e `prova`, falso in `release` (`PampaiVariant.Release`).
3. **`AiAssistProtocol` è `internal`**: `AiAssistProtocol.UNTRUSTED_CONTRACT` non si può scrivere fuori dall'engine. `AssistExecutor.CONTRACT = 1` è un letterale (con la prova che il negoziato offre `assist_untrusted`), e le prove usano un oggetto `Wire` con le stringhe del filo. → richiesta all'engine (sotto).
4. **Fuori dal mio perimetro esclusivo, per R34:** `DualSttEngine` (una riga per compilare, `67fef6f`) e `FreeOnlyTest.V1` (precondizione del parser R32, `f9718dd`), ciascuno in un commit a parte. Il primo lancio di `pampai-f4a1-finale` è fallito proprio su queste due prove di `:core-assistant` (`FreeOnlyTest.V1` e `MemoryF3RedTest.dbVersionIs8`, 2 su 681); corrette, la suite è stata rilanciata da capo con lo stesso nome.
5. **L'ospite non è iniettato nel provider**: Hilt non inietta i `ContentProvider`. `PampaiAssistHost` e `AssistGateActivity` lo chiedono all'applicazione (`AssistHostSource`), che lo prende pigramente da Hilt con `@EntryPoint`; le prove montano un'applicazione finta senza Hilt.
6. **`ready` ha la firma di R34** (`() -> ReadyState`): oltre al no dice all'app perché («PampAI si sta avviando», «Accendi Aria e aggiungi una chiave in PampAI»).
7. **Room v9 nello scheletro rosso**: entità, DAO, `AutoMigration(8, 9)` e `9.json` sono nel commit rosso, perché Room e KSP non compilano lo scheletro senza. Le prove di migrazione erano quindi già verdi in rosso.
8. **`history = none`**: in R34 `history` viaggia solo col **protocollo 5** (con `texts`), che PampAI in `.4a1` non parla (`texts = null`). Quindi non arriva ancora dal filo: la consegna a `history` la salta l'engine, e la parte di PampAI (l'esecutore con `call.history = none`) è provata da `AssistEphemeralTest.historyNoneLeavesNoTrace` e `AssistExecutorTest.historyNoneWritesNoUsage`. Con `history = none` l'esecutore **non scrive nemmeno `usage_events`** (più stretto del brief); restano le righe del registro della spesa (`BudgetAttempt`, solo numeri), perché la spesa va contata.
9. **Con strumenti, la risposta arriva intera alla fine** (`publishMinChars`/`publishMinMillis` al massimo): un testo provvisorio prima di un giro di strumenti potrebbe poi cambiare, e il filo verso l'app non sa ritirare il testo già mandato. Senza strumenti la risposta arriva a pezzi.
10. **Nessuna riprova dopo un guasto di trasporto**: `FailoverPolicy(maxWaits = 0)` e `SpendFence` (dopo un errore di rete, tempo, server o lettura la domanda non richiama il fornitore) realizzano «spesa incerta contata e mai ripetuta». Prezzo: un singhiozzo di rete diventa `failed` invece di una seconda prova.
11. **`MainActivity` non legge ancora `EXTRA_ASSIST_CHAT`/`EXTRA_ASSIST_APP`**: in `.4a1` non esistono chat «Dalle app», quindi `AiAssistChatLink.resolve` dà sempre `Home`. La lettura della chat la fa `.4a2`.
12. **`AssistantRuntime` non è stato modificato**: le domande delle app non ci passano mai (strada a parte), quindi non c'era niente da cambiare per non fermare la chat; lo provano `AssistParallelTest` e `neverTouchesChatRuntime`. `AssistantEngine` cambia di una riga solo perché il `when` su `Surface` è esaustivo.
13. **Due correzioni di fixture nel commit verde** (non asserzioni indebolite):
    - `AssistSpendTest.cap()`: i limiti per tentativo erano `1.000.000 + 1.000.000` gettoni contro un tetto di `1.000.000`, quindi il registro della spesa rifiutava **ogni** tentativo (`CAP_EXCEEDED`) e il tetto **di richieste** che la prova voleva misurare non entrava mai in gioco. Ora `10.000 + 10.000`. Il finto server risponde nel formato chiesto (a flusso o JSON), perché la «chat» concorrente della prova usa `complete`.
    - `AssistExecutorTest.turnFramedOnceByEngine`: le regole della pagina dell'engine (`system`) **nominano** il segno `<page-…>`, quindi contarlo su tutta la richiesta dava 2. Ora: esattamente una cornice nel messaggio dell'utente, e nella richiesta intera esattamente quante ne mette l'engine in `system + user` (PampAI non ne aggiunge).

## Difetti o richieste per l'engine

- **R-1 (richiesta):** rendere pubbliche le costanti del filo in `AiAssistProtocol` (almeno `UNTRUSTED_CONTRACT`, `CAP_UNTRUSTED` e i nomi dei metodi), o esporre un `AiAssistExecutor.UNTRUSTED_CONTRACT` pubblico: il brief chiede `override val untrustedContract = AiAssistProtocol.UNTRUSTED_CONTRACT`, che fuori dall'engine non compila.
- **R-2 (richiesta):** un `AiAssistPolicy.default(devBuild)` (o documentare il costruttore come strada giusta), visto che il brief e i campioni lo nominano.
- **R-3 (nota):** due cambi di R34 hanno rotto PampAI su `main` senza che nessuno se ne accorgesse (l'adozione `262c310` non compilava): `sttModel` diventato nullable (compilazione, `67fef6f`) e `ModelCatalog.openRouter` che non segna più gratis un Whisper con tariffa audio (comportamento, `f9718dd`; correzione giusta dell'engine, ma una prova di PampAI ne dipendeva). Una nota di migrazione nel changelog dell'engine avrebbe aiutato; e conviene che l'adozione di un'engine passi dalla suite completa.

## Richieste all'orchestratore

- Decidere se tenere la radice di build da riga di comando (`-Ppampai.buildRoot`) o correggere `local.properties` del worktree (io non l'ho toccato).
- Ripulire, se serve, il rapporto dei problemi scritto per errore in `C:\Users\casua\AppData\Local\PampAI-build\root\reports\problems\`.
- `.4a2`: leggere `EXTRA_ASSIST_CHAT`/`EXTRA_ASSIST_APP` in `MainActivity` e costruire la UI «Dalle app» su `AssistHistoryStore` (letture e cancellazioni già pronte e provate).

## Cosa non è stato verificato

- **Firme fra processi veri**: il cancello di `AiAssistHostProvider.trustedCaller` (UID del chiamante, `checkSignatures` fra due APK installati) e il `callingPackage` di `AssistGateActivity` sono provati solo con Robolectric (firme installate a mano nel `PackageManager` finto). Serve un emulatore con due app firmate (stessa firma e firma diversa).
- **Il foglio del consenso a schermo** (tema trasparente, tasti, rotazione) e l'apertura di `MainActivity` da un'altra app: solo prove Robolectric, niente dispositivo.
- **Fornitori veri**: la spesa, il 429 e i guasti sono provati su un server HTTP locale (`TinyHttpServer`) e su modelli finti, non su Groq/Gemini/OpenRouter.
- **Il grafo di Hilt** di `AssistHostEntryPoint` è controllato a compilazione (`assembleDebug`/`assembleProva` verdi), non eseguito in un'app avviata.
