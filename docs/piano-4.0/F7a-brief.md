# F12.pampai.7a · Ricevute semplici, fonti apribili, cartolina mappa e fonti del web (B7, P-41) — Brief

> **Ramo:** `f12/7a-ricevute-fonti` (staccato da `f12/20b-comandabile@77ee8000` · worktree PC `D:\t3-worktrees\pampai\f12-7a`)
> **Engine:** `v4.0.0-r38` (`2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`) — **NON toccare `engine/`**
> **Room:** resta fermo alla **v15** (`PAMPAI_DB_VERSION = 15`, nessuna migrazione, schemi `7.json..15.json` invariati)
> **Permessi Android:** **0 nuovi permessi** in `app/src/main/AndroidManifest.xml` e `core-assistant/src/main/AndroidManifest.xml`
> **Report di consegna:** `docs/piano-4.0/F7a-report.md` (committato sul ramo)
> **Fonti di specifica:** `docs/piano-4.0/piano.md` (§ `F12.pampai.7a`, § `.6` ordine sotto risposta, § `3.1` 4 A, § `7` P-41), `docs/piano-4.0/esplorazione/03-piano-chat-moderna.md` (§ `B7`), `docs/piano-4.0/brief-comune.md`, `engine/skill/fluid-engine/references/moduli/map.md`, `engine/engine-foundation/.../FluidPageAddress.kt`

---

## 1. Obiettivo

Portare in PampAI la sottofase **`F12.pampai.7a`** completa, senza cambiare lo schema Room (**v15**), senza gonfiare il prompt di sistema (`PromptTokenBudgetTest` fermo `<= +25 %`, zero nuovi gettoni nel prompt di sistema), e abilitando `:engine-map` (solo in `:feature-assistant`, mai in `:core-assistant`):

1. **Ricevute semplici e `RunSteps` fuori da chat e pop-up:**
   - Rimuovere la visualizzazione grezza `RunSteps(shown.run)` da `SessionCard.kt` (il pop-up di sistema) sostituendola con lo stesso `FluidAssistantReasoning` + `ChatSteps.fromRun(run, appPackage)` della chat (una riga pulita con l'icona dell'app, zero dettagli tecnici `router`/`chat`/`profondo`/ms/argomenti e zero icone Material `Icons.Rounded.AutoAwesome` visibili in chat o pop-up).
   - Mantenere `telemetry(run)` e le funzioni diagnostiche di `RunSteps.kt` a servizio della diagnostica / foglio «Dettagli» (`.15`), senza perderle.
   - Ripulire `ToolResultCards.kt` così che le ricevute di operazioni sotto la risposta siano compatte, leggibili, con l'icona reale dell'app (via `AppMetaCache`, fallback su glifo Fluid), esito onesto e apertura a un tocco — **preservando** le funzioni/contratti testati (`receiptOutcomeLabel`, `receiptTitle`, `receiptTrackLabels`, `receiptCanOpen`) e l'ordine esatto sotto ogni risposta verificato da `AnswerOrderTest`.

2. **Fonti apribili con icona dell'app e `ToolEntityRef.uri` (`FluidAddressTable`, F8.12):**
   - Ogni fonte restituita da uno strumento (letture e scritture: `ToolEntityRef.uri`, `ToolSourceRef.uri`, `ToolCard.open` e app chiamante verificata dal ponte `MountedCatalog` / `ConnectedApp`) diventa una fonte apribile (`AppSourceRef`) persistita in `runs.groupsJson` (zero cambio schema Room) e mostrata con l'icona reale dell'app.
   - Validazione rigorosa (`SafeSourceUri` in `:core-assistant`, allineata a `SafePageAddress` di `AppMetaCache.kt`):
     - Deep-link Pampa (`FluidAddressTable`, F8.12): schema `^[a-z][a-z0-9+.-]{1,31}$` esclusi schemi vietati (`http`, `file`, `javascript`, `content`, `data`, `intent`, `android-app`, `blob`, `about`, `vbscript`, `tel`, `sms`, `smsto`, `mms`, `mailto`, `geo`, `market`), host valido non vuoto, `userInfo == null`, porta assente o `1..65535`, zero caratteri di controllo/formato (`\p{Cc}`, `\p{Cf}`) anche dopo decode, max 2.048 car.; Intent sempre costruito con `Intent(ACTION_VIEW, uri).addCategory(CATEGORY_BROWSABLE).setPackage(verifiedPackage).addFlags(FLAG_ACTIVITY_NEW_TASK)`.
     - **Pacchetto verificato:** `verifiedPackage` viene solo dal catalogo collegato verificato per firma (`MountedCatalog.rawSets` / `ConnectedApp`) oppure dalle sorgenti di sistema note (`android.calendar` `content://com.android.calendar/events/<idNumerico>`, `android.clock` `AlarmClock.ACTION_SHOW_TIMERS`, `dev.pampa.fluidify`). Mai fidarsi di un package arbitrario scritto dal modello o in testo non strutturato.
     - Fallback pulito: se nessuna Activity gestisce il deep-link specifico, ripiega su `packageManager.getLaunchIntentForPackage(verifiedPackage)`, oppure restituisce un messaggio italiano chiaro senza mai crashare.
   - Estendere `ReceiptActions` per aprire sia `ToolReceipt` (con supporto a `ToolEntityRef.uri`, `ToolSourceRef.uri` e `ToolCard.open` oltre ai percorsi esistenti `spotify`, `android.calendar`, `android.clock`, `fluidify` che restano intatti) sia `AppSourceRef` direttamente.
   - Aggiornare `ReceiptCodec.encode`/`decode` in `:core-assistant` per preservare anche `ToolResultDetails.card` (`ToolCard`), in modo che `card.open` e eventuali coordinate siano persistenti anche dopo riavvio (e già pronti per `.7b`).

3. **Cartolina della mappa (`FluidMapPostcard`) per i luoghi:**
   - Abilitare `:engine-map` in `engine.properties` (`engine.modules=...,engine-map`), `settings.gradle` (`'engine-map'`) e `feature-assistant/build.gradle` (`implementation project(":engine-map")`). **Mai** in `:core-assistant`.
   - Aggiungere `FluidMapLicenses` (`dev.antigravity.fluidengine.map.FluidMapLicenses`) a `PampaiLicenses` in `feature-assistant/.../settings/SettingsRoute.kt` (regola licenze ODbL / MapLibre / OpenFreeMap / OpenMapTiles).
   - Aggiornare `PosizioneTool` (`core-assistant/.../tools/device/InfoTools.kt`) per restituire `ToolResultDetails(outcome = ToolOutcome.COMPLETED, data = json(lat, lon, title, address, accuracyMeters), entities = listOf(ToolEntityRef("android.location", "place", "$lat,$lon", uri = safeGeoUri)))` mantenendo invariata l'uscita testuale per il modello.
   - Estrarre al più un luogo primario (`PlacePin(lat, lon, title, subtitle, appPackage, openUri)`) da `PosizioneTool` o da qualsiasi `ToolResultDetails` con coordinate valide in `data` / `card.fields` (`lat`/`latitude`, `lon`/`lng`/`longitude`) o `geo:lat,lon` in `entities`/`sources`:
     - Validazione rigorosa: `lat.isFinite() && lat in -90.0..90.0`, `lon.isFinite() && lon in -180.0..180.0`, escludere `(0.0, 0.0)` sentinella, sanitizzare `title`/`subtitle` (no caratteri controllo, tetto lunghezza).
     - Persistere `place` in `runs.groupsJson` (zero cambio schema Room).
     - **Privacy:** mai scrivere coordinate nei log (regola `FluidMap` R7-C2); mai persistere né mostrare `PlacePin` su turni da telefono bloccato (`locked`) o da altre app (`fromExternalApp` / `Surface.ASSIST`).
   - Disegnare `AnswerMapPostcard` con `FluidMapPostcard(point = FluidGeoPoint(place.lat, place.lon), modifier = Modifier.fillMaxWidth().height(160.dp), title = place.title, onClick = { ... })`:
     - Il tocco apre l'`openUri` verificato (se presente e valido) oppure un `Intent(ACTION_VIEW, safeGeoUri)` sicuro (con gestione pulita se nessuna app mappe è installata).
     - Funziona in Robolectric con `LocalFluidMapEngine provides FluidSketchMapEngine()` e sul dispositivo con `FluidMapLibreEngine`.

4. **Fonti del web (B7, `P-41`):**
   - Raccogliere `WebSource(url, title, domain, snippet, provider, isGroundingRedirect)` in `PampaiToolContext` (thread-safe) da tutti i percorsi web del turno:
     - `CercaWebTool` via provider (`webSearch = true`) → `turn.citations` su **Groq (`P-41`, `browser_search`)**, **Gemini (`groundingChunks`)** e **OpenRouter (`web`)**;
     - `CercaWebTool` via ripiego DuckDuckGo → risultati `(title, url, snippet)`;
     - `LeggiPaginaTool` → `(url, title)` su lettura riuscita;
     - `WikipediaTool` → `(url, title, description)` su lettura riuscita.
   - Validazione e deduplica (`AnswerSources`):
     - Solo `http://` o `https://` validi (mai `javascript:`, `file:`, `data:`, `intent:`, `content:`), `userInfo == null`, zero caratteri di controllo, lunghezza max 2.048 car., deduplica per URL normalizzato, tetto 12 fonti per risposta.
   - **Gemini grounding redirect (`vertexaisearch.cloud.google.com/grounding-api-redirect/...`):**
     - Rilevare `isGroundingRedirect = true` quando l'host è `vertexaisearch.cloud.google.com` (o path `/grounding-api-redirect/...`).
     - In lista e nella pillola mostrare il **dominio pulito estratto dal `title`** (es. `"ansa.it"`, `"wikipedia.org"`), mai `vertexaisearch.cloud.google.com`.
     - **Risoluzione al tocco (`WebSourceResolver` in `:core-assistant`):** quando l'utente tocca una fonte con `isGroundingRedirect = true`, risolvere il redirect hop-by-hop (`instanceFollowRedirects = false`, `HEAD` con fallback `GET` su 405/501, max 5 salti, timeout breve 5 s, **SSRF-guarded** con `SafeFetch.resolveAndCheck` a ogni salto per impedire pivot su IP locali/privati) e aprire l'URL pubblico finale nel browser (`ACTION_VIEW` + `CATEGORY_BROWSABLE` + `FLAG_ACTIVITY_NEW_TASK`). Se la risoluzione fallisce o scade, aprire in sicurezza l'URL originale `https://vertexaisearch.cloud.google.com/...` verificato. Mostrare uno stato di caricamento leggero sulla riga durante la risoluzione e cancellare pulitamente se il foglio si chiude.
     - **Attribuzione Ricerca Google:** quando almeno una fonte nel foglio viene dal grounding Gemini (`provider == "gemini"`), mostrare nel fondo del foglio «Fonti» una riga sobria di attribuzione: `"Fonti trovate tramite Ricerca Google"`.
   - **Numeri in linea `¹ ² ³`:** secondo `piano.md` § `F12.pampai.7a`, i numeri in linea entrano solo se promossi dal banco: **non** iniettare numeri sintetici nel testo della risposta; mostrare sempre la riga/pillola **«Fonti · N»** e il foglio.
   - **Isolamento:** mai persistere/mostrare fonti web in risposte non fidate di «Dalle app» (`FromApps`, AI-52 / PA-21).
   - Persistere `webSources` in `runs.groupsJson` (zero cambio schema Room; sopravvive al riavvio).

5. **Ordine canonico sotto ogni risposta (`piano.md` § `.6` + `AnswerOrderTest`):**
   - Sotto ogni risposta nella chat (e in forma compatta nella `SessionCard` del pop-up, senza rompere la misura della card):
     1. Testo della risposta (Markdown)
     2. Eventuale `AnswerMapPostcard` (`FluidMapPostcard`, al più una)
     3. Ricevute (`ToolResultCards`) + fonti cliccabili app / riga **«Fonti · N»** (`AnswerSourcesRow`, apre `AnswerSourcesSheet` in `FluidGlassSheet` con `FluidListGroup` / `FluidListRow` / `FluidListDivider`, zero ripple Material — solo `fluidPressable` / componenti Fluid, pieno supporto `LocalFluidMotionPolicy.reducedMotion` e TalkBack)
     4. Riga azioni (`AnswerActionRow` + eventuale `FailureActionRow`)
     5. Al più una card (`AnswerCard`: ricordo / personalità / impostazione / consiglio modello)
     6. Fila unica di chip (`AnswerChipRow`: azioni + suggerimenti)

6. **Scenari `diProva` (`app/src/diProva`, MAI in `release`) per il collaudo combinato su Tab S9 (`.20b` + `.7a`):**
   - In `app/src/diProva/kotlin/dev/pampa/pampai/prova/ScriptedProvider.kt` aggiungere due copioni puliti (aggiornando eventuali test di `CopioneTest`):
     - `Copione.IMPOSTA("imposta")`: al 1º turno chiama `imposta` con `{"chiave":"suggerimenti","valore":"spento"}` (se presente negli strumenti offerti), al 2º turno conferma la modifica con una frase breve (permette di provare su Tab S9 la card Class A + Annulla + «Cosa ho cambiato» della `.20b` senza rete né chiavi!).
     - `Copione.FONTI("fonti")`: quando `request.webSearch == true` restituisce 3 `Citation` deterministiche (`https://www.wikipedia.org/wiki/Firenze`, `https://vertexaisearch.cloud.google.com/grounding-api-redirect/prova-f7a` con title `"ansa.it"`, `https://openfreemap.org/`); nel turno chat al 1º giro chiama `cerca_web` (`{"domanda":"Firenze"}`), al 2º giro risponde con un testo breve (permette di provare su Tab S9 «Fonti · 3» + foglio + dominio estratto da redirect Gemini senza rete né chiavi!).
     - Inoltre, se `copione == Copione.FONTI` o un terzo `Copione.LUOGO("luogo")`, fornire solo in `diProva` un gancio pulito (senza toccare il prompt né aggiungere tool in `release`!) così che `PosizioneTool` o il copione `luogo` possa produrre un `PlacePin` deterministico di prova (`43.7696, 11.2558`, `"Piazza della Signoria, Firenze"`) per verificare `FluidMapPostcard` con MapLibre reale sul Tab S9 senza richiedere il permesso posizione.

---

## 2. Vincoli tecnici inderogabili

- **Zero modifiche a `engine/`** (`git -C engine status --short` vuoto, commit fermo `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45`).
- **Room v15 invariato:** `PAMPAI_DB_VERSION = 15`, `7.json..15.json` intatti.
- **Zero nuovi permessi** nei manifest.
- **`:core-assistant` senza Compose / `engine-ui` / `engine-map` / `engine-ai-ui`.**
- **PA-03 (`strictToolExecution = true`)** intatto su tutti i percorsi.
- **Budget prompt invariato:** `PromptBuilder.buildSystem` **non** aggiunge testo/gettoni (`PromptTokenBudgetTest` deve passare com'è).
- **Guardia DEX:** tenere `AssistantMessage`, `SessionCard`, `AssistantEngine` modulari (`:app:verificaMetodiDexDebug` max PampAI `< 20.000`, max assoluto `< 60.000`).
- **Nomi `@Test`:** tutti i nuovi `@Test` devono avere nome `< 50` caratteri (ASCII camelCase).
- **Regole Fluid Engine:** nessun colore/raggio/stile scritto a mano (`MaterialTheme.colorScheme`, `FluidRadius`, `ContinuousCornerShape`, `FluidMotion`, `FluidListGroup`/`FluidListRow`/`FluidListDivider`, `FluidGlassSheet`, `fluidPressable` senza ripple Material).
- **Privacy & segreti:** mai stampare o loggare `local.properties`, chiavi o coordinate GPS (`lat`/`lon`).
- **Fine turno:** `git diff --check` pulito (0 trailing spaces), commit chiari in italiano sul ramo `f12/7a-ricevute-fonti`, push su `origin/f12/7a-ricevute-fonti`, report completo `docs/piano-4.0/F7a-report.md`.

---

## 3. Prove obbligatorie richieste

Scrivere prove mirate e lanciare la suite completa fresca (`--rerun`, dopo aver svuotato le cartelle XML `testDebugUnitTest`) sui 3 moduli (`:core-assistant`, `:feature-assistant`, `:app`) più `:app:lintDebug :app:assembleDebug :app:verificaMetodiDexDebug`:

1. **Core (`:core-assistant`):**
   - `AnswerSourcesTest`: estrazione/deduplica/cap di `WebSource` (Groq `P-41`, Gemini redirect `vertexaisearch.cloud.google.com` → dominio dal titolo, OpenRouter, DuckDuckGo, `leggi_pagina`, `wikipedia`), `AppSourceRef` (`ToolEntityRef.uri`, `ToolSourceRef.uri`, `ToolCard.open`), `PlacePin` (`PosizioneTool`, `data`, `card.fields`, `geo:`), rifiuto URL pericolosi (`javascript:`, `file:`, `intent:`, `userInfo`, `\u0000`, `\u202E`), coordinate non valide (`NaN`, `95.0`, `0.0/0.0`), isolamento `locked` e `fromExternalApp`.
   - `SafeSourceUriTest`: validazione `FluidAddressTable` F8.12 (`classeviva://`, `fluidweather://`, ecc.) con binding `setPackage`, rifiuto schemi vietati / `@` / caratteri controllo / porte invalide, validazione `geo:` e `https:`.
   - `WebSourceResolverTest`: risoluzione redirect Gemini hop-by-hop su server HTTP locale di prova (HEAD, fallback GET su 405, limite redirect, blocco SSRF verso `127.0.0.1`/privati, fallback sicuro all'URL originale su timeout/errore).
   - `ReceiptActionsOpenTest`: apertura `ToolEntityRef.uri` / `ToolCard.open` su package verificato con `setPackage`, fallback a `getLaunchIntentForPackage`, preservazione comportamenti calendario/orologio/Fluidify/Spotify, round-trip `ReceiptCodec` con `ToolCard`.
   - Persistenza `runs.groupsJson` (`webSources`, `appSources`, `place`) round-trip su Room v15 vero in memoria (anche retrocompatibilità su righe `groupsJson` vecchie senza i nuovi campi!).
   - `PosizioneToolTest`: controllo che `PosizioneTool` restituisca `ToolResultDetails` con coordinate valide e `geo:` URI.
2. **UI (`:feature-assistant`):**
   - `AnswerSourcesUiTest`: rendering «Fonti · N», apertura `AnswerSourcesSheet` con `FluidListGroup`/`FluidListRow`, dominio pulito per redirect Gemini + nota attribuzione Google, fonte app cliccabile con icona, TalkBack e `reducedMotion`, ordine canonico sotto la risposta (testo → mappa → ricevute/fonti → azioni → card → chip) senza rompere `AnswerOrderTest`.
   - `AnswerMapPostcardTest`: rendering `FluidMapPostcard` sotto la risposta usando `LocalFluidMapEngine provides FluidSketchMapEngine()`, assenza da `locked`, click che invoca apertura sicura.
   - `SessionCardStepsTest`: verifica che `SessionCard` usi `FluidAssistantReasoning` + `ChatSteps.fromRun` al posto di `RunSteps` grezzo (nessun `router`/`chat`/`ms` tecnico visibile nel pop-up).
3. **App (`:app`):**
   - Test per `Copione.IMPOSTA`, `Copione.FONTI` (e `Copione.LUOGO` se presente) in `app/src/testDebug`.
   - Verifica `engine-doctor` (`engine.properties` + `settings.gradle` allineati con `engine-map`).
