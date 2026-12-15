# Report — F12.pampai.7a · Ricevute semplici, fonti apribili, cartolina mappa e fonti del web (B7, P-41)

- **Ramo:** `f12/7a-ricevute-fonti` (da `84063f4`, il brief, su `f12/20b-comandabile@77ee8000`).
- **Commit:** vedi § 1.
- **Engine:** intatto a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (`git -C engine status --short` vuoto).
- **Room:** ferma alla **v15** (`PAMPAI_DB_VERSION = 15`), nessuno schema toccato (`7.json…15.json` invariati). Le fonti
  vivono in `runs.groupsJson` (tre campi facoltativi nuovi di `GroupsJson`), le schede `ToolCard` nel JSON delle ricevute.
- **Permessi:** **zero nuovi**. Il manifest unito di `:app` ha gli stessi 25 `uses-permission` di prima (§ 3.4).
- **`:core-assistant` resta senza Compose / `engine-ui` / `engine-map` / `engine-ai-ui`.**
- **Prompt:** nessun testo nuovo nel prompt di sistema e nessuna descrizione di strumento cambiata (§ 3.3).
- **Nomi dei `@Test` nuovi:** 74 test nuovi, tutti ASCII camelCase sotto i 50 caratteri (il piu' lungo ne ha 39).

## 1. Commit

| Commit | Contenuto |
|--------|-----------|
| (questo commit) | feat(F12.7a): ricevute semplici, fonti apribili, cartolina della mappa e fonti del web, con le prove e questo report |

## 2. Cosa c'e', area per area

### 2.1 Ricevute semplici, `RunSteps` fuori da chat e pop-up
- **`SessionCard`**: i passi di una risposta finita sono `FluidAssistantReasoning` con `ChatSteps.fromRun(run, appPackage)`,
  come in chat (`SessionSteps`, tag `session-steps`). Niente router/modelli/ms/argomenti. L'icona dell'app viene da
  `SessionOverlay`, che passa il pacchetto delle sole app collegate verificate (`connectedApps`, per nome).
- `RunSteps.kt` e' intatto: `telemetry(run)` e le funzioni diagnostiche restano per il foglio «Dettagli».
- **`ToolResultCards`** riscritto come un `FluidListGroup` di vetro con un `FluidListRow` per ricevuta: icona vera dell'app
  (`AppMetaCache`, una cache sola per processo) o glifo Fluid, titolo, esito onesto (`receiptOutcomeLabel`), tocco che apre
  e verifica, e l'azione accessibile «Apri e verifica». `receiptOutcomeLabel`, `receiptTitle`, `receiptTrackLabels` e
  `receiptCanOpen` sono invariati (le prove di `ToolResultCardsTest` passano senza modifiche).
- Le letture che hanno gia' un posto migliore non fanno una ricevuta: le letture web (le copre «Fonti · N»), `posizione`
  (la copre la cartolina) e le letture di un'app collegata gia' rappresentate da una fonte d'app. Le scritture restano
  sempre visibili.
- Nessuna `Icons.Rounded.AutoAwesome` nei file della chat e del pop-up (una prova lo controlla sul sorgente).

### 2.2 Fonti apribili (`sources/AnswerSources.kt`, `sources/SafeSourceUri.kt`, `receipts/ReceiptActions.kt`)
- **`SafeSourceUri`** (core, codice puro) ricalca `SafePageAddress`: schema `^[a-z][a-z0-9+.-]{1,31}$` fuori dall'elenco
  vietato del brief (anche `http`/`https` per i deep link d'app), host valido, niente `userInfo` ne' `@`, porta assente o
  `1..65535`, niente `\p{Cc}`/`\p{Cf}` anche dopo il decode, al piu' 2.048 caratteri. `deepLinkIntent` costruisce sempre
  `Intent(ACTION_VIEW, uri).addCategory(CATEGORY_BROWSABLE).setPackage(verifiedPackage).addFlags(FLAG_ACTIVITY_NEW_TASK)`.
  `geoUri` scrive `geo:lat,lon?q=lat,lon` con `Locale.ROOT` solo da coordinate valide (finite, in scala, non `0,0`).
- **Da dove viene il pacchetto.** `TracedTool` riceve `appPackage` solo dal catalogo del ponte verificato per firma
  (`RegistryBuilder`, `set.catalog.packageName`). Gli strumenti locali non hanno pacchetto: le fonti di sistema seguono regole
  fisse (`android.calendar` → `content://com.android.calendar/events/<id numerico>`, `android.clock` →
  `ACTION_SHOW_TIMERS`, Fluidify → il suo lanciatore). Il modello non puo' mai scrivere un pacchetto.
- **`AnswerSourceCollector`** (sincronizzato, uno per domanda in `PampaiToolContext`) raccoglie le fonti d'app da ogni
  risultato tipizzato: `ToolCard.validated()?.open`, poi `ToolEntityRef.uri`, poi `ToolSourceRef.uri`. Tiene al piu' due
  indirizzi validi per app (tetto 6 fonti d'app); un indirizzo vale piu' di una fonte nuda; gli `ERROR` non danno fonti.
- **`ReceiptActions`**:
  - `open(receipt)`: i percorsi di prima (Spotify, calendario, orologio, Fluidify) sono intatti e vengono prima. Poi, per lo
    strumento di un'app collegata, il pacchetto lo chiede al catalogo **di adesso** (mai alla ricevuta) e prova gli
    indirizzi in ordine.
  - `openSource(AppSourceRef)`, `openPlace(PlacePin)`, `openWeb(WebSource)`.
  - Ripiego comune: deep link → `getLaunchIntentForPackage(verifiedPackage)` → messaggio in italiano. Le eccezioni
    `ActivityNotFoundException` e `SecurityException` diventano un messaggio, mai un crash.
- **`ReceiptCodec`** scrive e rilegge `ToolResultDetails.card`. Una scheda salvata male si scarta e la ricevuta resta.

### 2.3 Cartolina della mappa
- `engine-map` abilitato in `engine.properties`, `settings.gradle` e `feature-assistant/build.gradle`, mai in
  `:core-assistant`. `FluidMapLicenses` e' entrato in `PampaiLicenses`.
- **`PosizioneTool`**: il testo per il modello e' identico; in piu' `result = ToolResultDetails(COMPLETED, data {lat, lon,
  title, address?, accuracyMeters}, entities = [ToolEntityRef("android.location", "place", "$lat,$lon", uri = geo:)])`.
  Con coordinate non valide il risultato manca e il testo basta. Nessuna coordinata va nei log.
- **`AnswerSources.placeOf`** estrae al piu' un luogo per risposta da `data`, `card.fields` (`lat`/`latitude`,
  `lon`/`lng`/`longitude`), da un `geo:` in `entities`/`sources` o dall'id di `android.location`. Il titolo e il
  sottotitolo sono ripuliti e tagliati, le coordinate arrotondate a 5 decimali; `openUri` c'e' solo con un pacchetto
  verificato.
- **Isolamento:** `PampaiToolContext.answerSources` applica `AnswerSources.isolate` al salvataggio. Con
  `fromExternalApp || surface == Surface.ASSIST` («Dalle app») non resta niente; da bloccato restano solo le pagine web.
  La UI lo riapplica (`AnswerEvidence(locked = …)`), cosi' anche una risposta di prima non mostra la mappa a telefono
  bloccato.
- **`AnswerMapPostcard`** e' `FluidMapPostcard`, alta 160 dp in chat e 120 dp nel pop-up. Il tocco apre l'`openUri`
  verificato o un `geo:` sicuro; senza app di mappe compare la frase «Nessuna app di mappe installata» (in una live region).
  Le coordinate si controllano prima di `FluidGeoPoint`, che altrimenti lancerebbe un'eccezione con le coordinate nel
  messaggio. TalkBack legge «Mappa: ‹titolo›», mai le coordinate.

### 2.4 Fonti del web (B7, P-41)
- **Raccolta** in `PampaiToolContext.sources` da:
  - `cerca_web` via provider: `turn.citations` con l'id del provider (`groq` / `gemini` / `openrouter`);
  - il ripiego DuckDuckGo (le pagine di DuckDuckGo stesse escluse);
  - `leggi_pagina` (l'indirizzo finale del documento);
  - `wikipedia`.
- **Regole:** solo `http`/`https` validi; deduplica per indirizzo normalizzato (host senza `www`, porta, percorso senza `/`
  finale, query); tetto di 12 per risposta; titoli e snippet ripuliti e tagliati.
- **Rinvii di Gemini** (`vertexaisearch.cloud.google.com` o percorso `/grounding-api-redirect/`): `isGroundingRedirect = true`.
  Il dominio e' preso dal titolo (`ansa.it`), oppure vale «Ricerca Google» se il titolo non ne contiene uno.
  `vertexaisearch` non compare mai a schermo.
- **`WebSourceResolver`** (core), al tocco:
  - risolve un salto alla volta (`instanceFollowRedirects = false`), con `HEAD` e ripiego `GET` su 405/501;
  - al piu' 5 salti e 5 s in tutto;
  - prima di **ogni** salto chiama `SafeFetch.resolveAndCheck` e lega la connessione all'indirizzo verificato
    (`openPinnedConnection`);
  - e' cancellabile e non scarica corpi;
  - se qualcosa non va, apre il rinvio originale gia' verificato.
- **UI** (`AnswerSourcesRow`, `AnswerSourcesSheet`):
  - le app sono pillole `FluidChip` con l'icona vera e il nome, al piu' 3; la pillola «Fonti · N» compare se ci sono pagine
    web o piu' app di quante pillole stanno;
  - il foglio e' un `FluidGlassSheet` con i gruppi «App» e «Pagine web» (`FluidListGroup` / `FluidListRow` /
    `FluidListDivider`);
  - sulla riga toccata compare lo stato leggero «Apro la pagina…», solo testo, quindi niente animazione col movimento
    ridotto;
  - chiudere il foglio (anche col Back) annulla la risoluzione;
  - in fondo c'e' «Fonti trovate tramite Ricerca Google» quando una fonte viene dal grounding di Gemini;
  - TalkBack: i titoli dei gruppi sono `heading()`, la pillola ha una descrizione con il numero, gli avvisi sono in una
    live region.
- Niente numeri sintetici `¹²³` nel testo.

### 2.5 Ordine sotto la risposta
`AnswerEvidence` in `AssistantMessage` e, compatto, in `SessionCard` mette in fila **testo → cartolina → ricevute → app e
«Fonti · N» → azioni → card → chip**. `AnswerOrderTest` passa senza modifiche. `AnswerSourcesUiTest` controlla l'ordine
completo sullo schermo e nell'albero di TalkBack.

### 2.6 Copioni `diProva` (solo `app/src/diProva`)
- `imposta`: chiama `imposta` con `{"chiave":"suggerimenti","valore":"spento"}`, poi «Fatto: ho spento i suggerimenti…».
- `fonti`: con `webSearch = true` torna le tre `Citation` fisse del brief (il rinvio col titolo `ansa.it`); altrimenti chiama
  `cerca_web` con `{"domanda":"Firenze"}` e poi risponde con un testo breve.
- `luogo`: chiama `posizione`, poi «Sei in Piazza della Signoria…».
- **Il gancio del luogo:**
  - `ProvaPlaceSource` (core, `@Multibinds`, insieme vuoto di serie) e `CopionePlaceSource` (solo `diProva`, `@IntoSet`)
    danno `43.7696, 11.2558`, «Piazza della Signoria, Firenze» con i copioni `luogo` e `fonti`;
  - `RegistryHolder` lo consulta solo con `PampaiVariant.testBuild`, e `PosizioneTool` ricontrolla `ctx.variant.testBuild`;
  - in `release` l'insieme e' vuoto e nessuno lo guarda; il prompt e gli strumenti sono invariati.

## 3. Verifica fresca

Tutto su Cloud VM, attraverso gradle-slots, con `--no-daemon --no-watch-fs --max-workers=2
-Ppampai.buildRoot=/home/builder/pampai-build/active`, sull'albero di questo commit.

### 3.1 Test unitari (XML freschi)

Comando: `:core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug
:app:assembleDebug :app:verificaMetodiDexDebug --rerun --continue --no-build-cache`, dopo aver svuotato le tre cartelle
`{core-assistant,feature-assistant,app}/test-results/testDebugUnitTest`. Risultato: **BUILD SUCCESSFUL** in 297 s
(`pampai-f7a-verifica-senza-cache`). I tre task di test sono stati eseguiti davvero (nessuno `UP-TO-DATE` o `FROM-CACHE`).

| Modulo | Classi | Test | Fallimenti | Errori | Saltati |
|--------|--------|------|------------|--------|---------|
| `:core-assistant` | 171 | 1.399 | 0 | 0 | 0 |
| `:feature-assistant` | 113 | 792 | 0 | 0 | 0 |
| `:app` | 21 | 151 | 0 | 0 | 0 |

**Come ci sono arrivato.**
- **Prima corsa intera** (senza ancora le due prove aggiunte per ultime): tutto verde, 1.398 / 791 / 151.
- **Seconda corsa**, sull'albero finale: un solo rosso,
  `MemoryClassificationIntegrationTest.actualEngineNeverPublishesPrivateDoneBeforeDeferredSqliteCommitSucceeds`, con
  `IllegalStateException: Foreign Key Constraints cannot be enabled or disabled while there are transactions in progress`
  (riga 289).
  - L'errore arriva prima di qualunque domanda: la prova chiama `setForeignKeyConstraintsEnabled(true)` subito dopo
    `createConversation`, e si scontra con una transazione di Room ancora aperta in sottofondo. E' una corsa della prova
    stessa; non tocca codice di questo pacchetto.
  - Nella prima corsa la stessa prova era verde, e rilanciata da sola e' verde (11/11).
- **Terza corsa:** verde, ma i test di feature e app erano `FROM-CACHE`. Il `--rerun` di Gradle vale solo per il task che
  lo precede (`verificaMetodiDexDebug`), e la cache di build li ha ripresi dalla corsa prima, sullo stesso codice.
- **Corsa che conta:** ho svuotato di nuovo gli XML e rilanciato con `--no-build-cache`. E' la corsa della tabella qui
  sopra, in cui tutti e tre i moduli sono stati rieseguiti.
- **Le prime due prove nuove andate in rosso**, prima di questa corsa, erano mie:
  - due asserzioni di `PosizioneToolTest`: in release, il permesso negato da' un risultato `ERROR`, non `null`;
  - la fixture di `ReceiptActionsOpenTest`: l'equivalenza ripetuta urtava l'indice unico di `tool_operations`.

### 3.2 Build
- **`lintDebug`:** **0 errori**, 70 avvisi, 1 suggerimento.
  - 42 sono quelli gia' noti dalla `.20b`: versioni delle dipendenze e dell'AGP (31), manifest (4), `TrustAllX509TrustManager`
    (3), `ObsoleteSdkInt` (2), `UseKtx` (2).
  - I **28 in piu' sono tutti `LogNotTimber`**. La regola arriva con Timber, che MapLibre (`org.maplibre.gl:android-sdk`)
    si porta dietro col suo jar di lint, e segnala chiamate `android.util.Log` gia' esistenti, in file che questo pacchetto
    non tocca: `debug/KeysImportReceiver.kt` (19), `prova/CopioneReceiver.kt` (3), `PampaiApplication.kt` (3),
    `debug/FaultInjector.kt`, `assist/PampaiInteractionService.kt`, `assist/PassthroughRecognitionService.kt`.
  - Non li ho spenti, perche' sarebbe servito toccare `app/build.gradle`: decide l'orchestratore (§ 4.8).
- **`assembleDebug`:** `app-debug.apk` prodotto.
- **`verificaMetodiDexDebug`:** PASS. Il metodo piu' grande di PampAI resta `ResearchRunner.runTranche`, con 11.280 unita'
  (soglia 20.000). Il piu' grande in assoluto e' `FPREngine.<clinit>` di bouncycastle, con 28.949 unita' (soglia 60.000).

### 3.3 Gettoni (`PromptTokenBudgetTest`, dall'XML fresco)
Verde, e con gli stessi numeri della `.20b`, quindi **zero gettoni nuovi**:

| Misura | Valore |
|--------|--------|
| Prompt di sistema | 1.448 gettoni (5.069 caratteri) |
| Due strumenti | 235 gettoni |
| Domanda col contesto | 68 gettoni |
| Domanda tipica con due strumenti | 1.751 gettoni, +24,3% su 1.409 (soglia 25%) |

La descrizione di `posizione` e quella degli altri strumenti sono invariate.

### 3.4 Altri controlli
- `git -C engine status --short` vuoto, `git -C engine rev-parse HEAD` = `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`.
- `git diff --stat 77ee8000 -- core-assistant/schemas` vuoto; `PAMPAI_DB_VERSION = 15`.
- **Manifest unito di `:app` (debug):** gli stessi **25** `uses-permission` del manifest unito di prima della `.7a` (build
  del 14/12, senza `engine-map`), e nessun componente nuovo (activity, service, provider, receiver, meta-data).
- `git diff --check 77ee8000..HEAD` → uscita 0.
- `PA-03`: `strictToolExecution = true` intatto. Nessuno strumento nuovo; `posizione` ha lo stesso schema vuoto.
- Nessun import Compose / `engine-ui` / `engine-map` / `engine-ai-ui` in `core-assistant/src/main/kotlin`
  (`EngineModulesAlignmentTest` controlla anche `core-assistant/build.gradle`).
- `local.properties` mai letto ne' stampato. Le prove usano solo dati finti e luoghi pubblici (una piazza).

### 3.5 Non verificato
- **Nessuna prova su dispositivo** (Tab S9 o emulatore): MapLibre vero, l'apertura reale dei deep link e la risoluzione di
  un vero rinvio di Gemini su rete pubblica non sono provati qui. In Robolectric la mappa e' quella disegnata dall'engine
  (`FluidSketchMapEngine`); i rinvii si provano su un server HTTP locale.
- Il percorso `cerca_web` → `turn.citations` e' provato per forma e regole (`AnswerSourcesTest`, copione `fonti`), non
  contro i servizi veri.

## 4. Scelte di dettaglio e deviazioni

1. **`app/src/main/AndroidManifest.xml` toccato (non assegnato).** L'AAR di MapLibre dichiara INTERNET,
   ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE e la posizione. Le altre c'erano gia'; solo `ACCESS_WIFI_STATE` sarebbe entrata
   nuova nel manifest unito. Una riga `tools:node="remove"`, con commento, la toglie, cosi' il manifest unito ha esattamente
   gli stessi 25 permessi di prima. Le tessere arrivano via INTERNET, che c'era gia'.
2. **`WebTools.kt`:** `USER_AGENT` e `SafeFetch.openPinnedConnection` passano da `private` a `internal`, perche'
   `WebSourceResolver` riusa la stessa connessione legata all'indirizzo verificato invece di duplicarla. Il comportamento
   non cambia.
3. **`RegistryHolder`:** il costruttore `@Inject` prende anche l'insieme facoltativo `Set<ProvaPlaceSource>` (vuoto di
   serie); il costruttore senza argomenti resta. `TracedTool` prende `appPackage` (facoltativo).
4. **`SessionOverlay.kt` e `SettingsRoute.kt` toccati:** il primo passa a `SessionCard` `appPackage` e `locked`, il secondo
   aggiunge `FluidMapLicenses`, come chiede il brief.
5. **Pacchetto di una fonte salvata.** Un `AppSourceRef` letto da `groupsJson` porta il pacchetto verificato al momento
   della risposta. `openSource` lo usa dopo aver ricontrollato forma e indirizzo, e l'Intent resta legato con `setPackage`.
   Una ricevuta, invece, rilegge sempre il catalogo di adesso: se l'app non e' piu' collegata, «Apertura non disponibile».
6. **Rilettura dal disco:** `decodeSources` decodifica voce per voce e poi applica `AnswerSources.revalidate` (le stesse
   regole dell'ingresso). Una voce rovinata si perde da sola; la risposta e le altre voci restano.
7. **`ReceiptActions` riceve `RegistryHolder` e `WebSourceResolver`** (Hilt). L'unica altra prova che lo costruiva lo
   prende gia' come mock.
8. **`LogNotTimber` (lint):** sono 28 avvisi nuovi su codice gia' esistente, portati dal jar di lint di Timber che arriva
   con MapLibre (§ 3.2). Spegnere la regola in `app/build.gradle` (`lint { disable "LogNotTimber" }`) e' una riga, ma il
   file non e' fra quelli assegnati: lo lascio all'orchestratore.
9. **Una sola cartolina per risposta, e solo con coordinate verificate.** Una lettura di `posizione` non fa ricevuta,
   perche' la cartolina la rappresenta gia'. Da bloccato non c'e' ne' cartolina ne' ricevuta di `posizione`, come vuole la
   regola di privacy.

## 5. Mappa dei file toccati

### `:core-assistant` (main)
- nuovi: `sources/AnswerSources.kt`, `sources/SafeSourceUri.kt`, `sources/WebSourceResolver.kt`,
  `debug/ProvaPlaceSource.kt`;
- modificati: `db/ConversationsRepository.kt`, `receipts/ReceiptActions.kt`, `receipts/ReceiptCodec.kt`,
  `runtime/AssistantEngine.kt` (una riga: `sources =` in `addRun`), `tools/PampaiToolContext.kt`,
  `tools/RegistryBuilder.kt`, `tools/ToolSupport.kt`, `tools/device/InfoTools.kt`, `tools/web/WebTools.kt`.

### `:feature-assistant` (main)
- nuovi: `chat/AnswerEvidence.kt`, `chat/AnswerMapPostcard.kt`, `chat/AnswerSourceOpener.kt`, `chat/AnswerSourcesRow.kt`;
- modificati: `chat/ChatMessages.kt`, `chat/ToolResultCards.kt`, `session/SessionCard.kt`, `session/SessionOverlay.kt`,
  `settings/SettingsRoute.kt`, `build.gradle`.

### `:app` e radice
- `app/src/main/AndroidManifest.xml` (§ 4.1), `app/src/diProva/.../prova/ScriptedProvider.kt`, `.../prova/CopioneAi.kt`;
- `engine.properties`, `settings.gradle`.

### Prove nuove
- core: `AnswerSourcesTest` (16), `SafeSourceUriTest` (7), `WebSourceResolverTest` (11), `ReceiptActionsOpenTest` (15),
  `AnswerSourcesPersistenceTest` (4), `PosizioneToolTest` (4), `ForceWebSearchTest` (+1), `RuntimeBudgetIntegrationTest` (+1);
- feature: `AnswerSourcesUiTest` (9), `AnswerMapPostcardTest` (4), `SessionCardStepsTest` (4), fixture
  `AnswerSourcesFixture.kt`;
- app: `CopioneFontiTest` (7, in `testDebug`), `EngineModulesAlignmentTest` (3).

## 6. Chiusura verifica Giro 1 (`F7a-verifica1-neon.md`)
- **B-1 (`AnswerSources.kt`, `WebSourceResolver.kt`):** `isGroundingRedirect` ora richiede `host == vertexaisearch.cloud.google.com` (nessun `||` sul solo percorso, predicato `isRedirect` iniettabile per i test locali); `titleDomain` accetta solo domini ben formati (`DOMAIN_LIKE`) ripiegando su «Ricerca Google» per i titoli liberi.
- **B-2 (`ReceiptActions.kt`):** `openSource` e `openPlace` ricontrollano sempre `appPackage in registry.catalog.value.connectedPackages` contro il catalogo vivo verificato per firma.
- **B-3 (`AssistantEngine.kt`, `DispatchAudit.kt`, `RuntimeBudgetCoordinator.kt`):** riabilitato `webSearchViaProvider` su Groq con `modelPolicy != null` ammettendo `GroqProvider.SEARCH_MODEL` **solo** quando `webSearch == true` sullo stesso `ProviderId.GROQ` (sbloccati Groq `P-41` in chat/pop-up e copione `fonti` offline).
- **C-1 (`AnswerEvidence.kt`):** con `locked = true` soppresse anche `ToolResultCards` (nessuna ricevuta di app o locale su blocco schermo).
- **C-2 (`WebSourceResolver.kt`, `WebTools.kt`):** risoluzione interamente su `Dispatchers.IO`, tempo residuo passato a `connectTimeout`/`readTimeout`/`PinnedSslSocketFactory` con chiusura del socket TCP pendente su cancellazione, rilevamento cicli `visited`, tetto `MAX_LENGTH` su `Location` e arresto su downgrade HTTPS→HTTP previa verifica SSRF.
- **C-3 (`ReceiptActions.kt`):** `openVerified` tenta tutti i candidati URI in ordine prima di ripiegare sul lanciatore.
- **C-4 (`SafeSourceUri.kt`, `AnswerSources.kt`):** `uri.normalizeScheme()` sui link validati e normalizzazione di `-0.0` in `geoUri` e `round5`.
- **C-5 (`AnswerSourcesRow.kt`):** eliminato sottotitolo duplicato quando `app.title == null`, azzerato `notice` alla chiusura del foglio e mostrata la pillola «Fonti · N» anche quando una sola app ha più indirizzi distinti.
- **N-2 (`app/build.gradle`):** aggiunto `lint { disable 'LogNotTimber' }` per azzerare i 28 warning transitivi di MapLibre/Timber.
- **N-3 (`PampaiToolContext.kt`):** `answerSources` applica l'isolamento `locked = locked || untrustedInput` anche sulle condivisioni non confermate.

## 7. Correzioni dopo il collaudo su Galaxy Tab S9 (.20b e .7a)

Il commit `02104c0a` segue `40db93d2` su `f12/7a-ricevute-fonti`. Le prove Compose con Robolectric simulano anche
il tablet da 800 × 1280 dp a densità doppia (1600 × 2560 px). Non ho usato dispositivi o emulatori. La resa ottica
del vetro e il contrasto sul pannello fisico restano da verificare sul Tab S9.

| Intervento | Implementazione | Prova |
|---|---|---|
| Altezza e titolo del foglio | In `AnswerSourcesRow.kt` il portale Fluid in modalità `Sheet` misura il contenuto fino al limite dell'engine di 640 dp. `FluidSheetScaffold` tiene fissi titolo e «Chiudi». Le sole pagine web hanno il titolo «Pagine web». Con app e pagine il titolo è «Fonti» e ogni gruppo ha la sua intestazione. Il dominio uguale al titolo sparisce dal sottotitolo, conservando l'attribuzione. | `AnswerSourcesUiTest` verifica tre fonti nella metà inferiore del tablet, titolo semantico, dominio unico anche con maiuscole diverse, scorrimento fino alla dodicesima fonte, chiusura e annullamento della risoluzione. |
| Scheda dell'impostazione | `SettingNoticeCard.kt` usa il vetro e il bordo di `FluidCard` come «Un consiglio», con lo stesso ripiego opaco quando è presente l'aurora. Icone e distanze sono Fluid. | `SettingNoticeCardTest.normalCardUndoesAndOpensHistory` misura i due margini verticali e prova i comandi. `SettingChangesRouteTest.sessionCardShowsUndoAndClose` prova il pop-up. |
| Stato dopo Annulla | `SettingNoticeCard.kt` mostra il titolo in `titleMedium`, seguito da «Cambio annullato» e «Valore ripristinato: Acceso». Se il valore precedente manca, omette la riga. | `SettingNoticeCardTest` controlla posizione, testo, nodo unito per TalkBack e assenza del valore superato anche con dati incompleti. |
| Cosa ho cambiato | `SettingChangesRoute.kt` limita titolo e lista con `FluidScreen.contentMaxWidth`. I 760 dp predefiniti delle impostazioni lasciavano solo 20 dp per lato su 800 dp. Ho usato la misura di lettura di PampAI da 600 dp, condivisa in `PampaiTheme.kt`. Il tasto occupa lo spazio laterale di `FluidListRow` quando la colonna raggiunge `FluidColumnsDefaults.MinColumn` alla scala del testo. | `SettingChangesRouteTest` misura la centratura e la posizione di «Annulla» sul tablet, il ripiego sotto il testo a 320 dp e il clic. |
| Distanze sotto la risposta | `AnswerSourcesRow.kt` applica `FluidMetrics.GroupSpacing` sopra e sotto le fonti. | `AnswerSourcesUiTest.sourcesLeaveRoomBeforeTip` misura lo spazio fra testo, pillola e consiglio a comandi chiusi. |
| Italiano nei copioni | `ScriptedProvider.kt` usa «scheda» e «non è» nei messaggi di prova. | `CopioneFontiTest` controlla sia la conferma sia lo strumento assente. |
| Colonna e chip del modello | `ChatRoute.kt` applica i margini prima del limite di lettura del campo. `AssistantControls.kt` usa `onSurface` per testo e freccia del comando compatto. | `ReadingWidthTest` verifica allineamento sul tablet e margini del telefono. `ModelControlTalkBackTest` controlla nome e azione, senza misurare il contrasto. |

Il cerchio del contesto e la sfocatura superiore restano invariati. La seconda viene da
`engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidScreen.kt:2954`, che disegna il bordo
superiore con `FluidScrollEdgeStrip` (`FluidScrollEdge.kt:245` nella stessa directory).

### Verifica delle correzioni

- Con `gradle-slots` e radice `/home/builder/pampai-build/f7a-copioni`, la corsa mirata `f7a-tab-ui` ha superato
  31 prove di interfaccia e 10 dei copioni. I sei nuovi nomi di prova sono sotto i 50 caratteri.
- Engine fermo a `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`, Room v15, manifest e `PromptTokenBudgetTest` invariati.
- La prima corsa completa, `f7a-tab-verifica`, ha perso il runner con codice 143. Gradle ha terminato i processi
  producendo gli XML verdi, l'APK e i report. La coda l'ha segnata come abbandonata, senza riga finale.
- Dopo la chiusura dei processi ho spostato gli XML precedenti fuori dalle cartelle di test e ripetuto i sei task
  nello stesso worktree con `--rerun` per ciascuno, `--continue --no-build-cache --no-daemon --no-watch-fs --max-workers=2`.
  La coda ha confermato `FINE f7a-tab-finale: PASS`, uscita 0 in 433 s, posto 3 rilasciato.
- I 2.364 test sono passati tutti, senza errori, fallimenti o esclusioni.

| Modulo | Classi | Test |
|---|---:|---:|
| `:core-assistant` | 171 | 1.409 |
| `:feature-assistant` | 113 | 800 |
| `:app` | 21 | 155 |

`:app:lintDebug` è riuscito con 0 errori, 42 avvisi e 1 suggerimento. Nessuna segnalazione nei file modificati.
`:app:assembleDebug` e `:app:verificaMetodiDexDebug` sono riusciti. Il metodo più grande di PampAI misura 11.280
unità su 20.000 e il massimo assoluto è 28.949 su 60.000.
L'APK debug ha SHA-256 `07219a5cbbc4de5bd8d77a64a9f5c5597b7e0ee126de07750481ce094890f03f`.
