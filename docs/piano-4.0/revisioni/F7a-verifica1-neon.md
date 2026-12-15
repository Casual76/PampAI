# Verifica indipendente Giro 1 · `F12.pampai.7a — Ricevute semplici, fonti apribili, cartolina mappa e fonti del web (B7, P-41)`

- **Revisore:** verifica indipendente (Giro 1, sola lettura su codice, test, manifest, dipendenze e configurazione)
- **Modalità:** **Gradle NV · dispositivo NV** (nessun build, nessun test eseguito, nessun emulatore/dispositivo/adb, nessuna lettura di `local.properties`)
- **Worktree:** `D:\t3-worktrees\pampai\f12-7a` (ramo `f12/7a-ricevute-fonti`)
- **Base (`77ee8000`):** `77ee8000` (diff `77ee8000..f7d012f5`, 42 file, +3698/−84)
- **HEAD verificato:** `f7d012f5a1b20daa18bce7b5775af422c4e78df9`
- **Engine verificato:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (pulito)

## Verdetto

**`DA CORREGGERE`**

L'architettura complessiva della `.7a` è pulita e ben isolata: tutti i controlli meccanici sono verdi (`HEAD`, `git diff --check`, `engine/` pulito, Room v15 e schemi invariati, zero Compose/UI/mappa in `:core-assistant`, `PA-03` e `PromptBuilder.buildSystem` intatti, 74 nuovi `@Test` tutti sotto i 50 caratteri con massimo 39, R8 coperto dalle consumer rules di Kotlinx Serialization e MapLibre, rimozione `ACCESS_WIFI_STATE` sicura verificata sul bytecode e `.so` di MapLibre 13.7.1, `ProvaPlaceSource` inattivo al 100 % in `release`, zero coordinate GPS in log/eccezioni/TalkBack, `FluidMapLicenses` incluso in `PampaiLicenses`, ordine sotto la risposta fedele al § `.6`).

L'audit sul codice reale ha tuttavia individuato **3 rilievi `BLOCCANTI`** (spoofing di dominio e probing HTTP indesiderato in `AnswerSources.isGroundingRedirect` / `titleDomain`, fiducia su `appPackage` persistito in `openSource`/`openPlace` senza verifica del catalogo firmato vivo, `webSearchViaProvider` disabilitato su Groq con `modelPolicy != null` che rende inattivi sia Groq `P-41` in chat/pop-up sia il copione `fonti` offline) e **5 rilievi `DA CORREGGERE`** (perdita di isolamento `locked = true` su `ToolResultCards` in `AnswerEvidence`, lacune di hardening in `WebSourceResolver`/`PinnedSslSocketFactory`, arresto al primo candidato valido in `openVerified`, mancata normalizzazione schema maiuscolo e `-0.0` in `SafeSourceUri`, rifiniture di stato e UI in `AnswerSourcesRow`/`AnswerSourcesSheet`).

---

## 1. BLOCCANTI

### B-1 · `AnswerSources.isGroundingRedirect` accetta qualunque host con percorso `/grounding-api-redirect/` (spoofing dominio, falsa attribuzione Google e probing HTTP) e `titleDomain` copia titoli arbitrari in `domain`
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/sources/AnswerSources.kt:78, 123-127, 133-144, 282-286`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/sources/WebSourceResolver.kt:43`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/sources/WebSourceResolverTest.kt:29`
- **Causa concreta:**
  1. `isGroundingRedirect` (`AnswerSources.kt:126`) usa `||` anziché vincolare l'host:
     `return host == GROUNDING_HOST || uri.path.orEmpty().startsWith(GROUNDING_PATH)`
     La condizione è stata allargata con `||` soltanto perché `WebSourceResolverTest` potesse usare `http://127.0.0.1:<porta>/grounding-api-redirect/...` (`WebSourceResolverTest.kt:29`). In produzione, qualunque URL di un sito terzo (da DuckDuckGo, Groq, OpenRouter o `leggi_pagina`) con percorso `/grounding-api-redirect/...` viene trattato come rinvio del grounding di Gemini:
     - **Spoofing del dominio:** `AnswerSources.web` (righe 135–140) nasconde l'host reale dell'attaccante e mette in `WebSource.domain` il risultato di `titleDomain(cleanTitle)` (il `<title>` scelto dalla pagina stessa, es. `poste.it` o `ansa.it`);
     - **Falsa attribuzione Google:** `AnswerSourceSet.googleGrounded` (riga 78) diventa `true`, mostrando «Fonti trovate tramite Ricerca Google» e «Trovata con Ricerca Google» su risultati estranei a Google;
     - **Probing HTTP indesiderato:** al tocco, `WebSourceResolver.resolve` (riga 43) lancia fino a 6 richieste `HEAD`/`GET` verso l'host terzo dallo stack HTTP interno di PampAI.
  2. `titleDomain` (`AnswerSources.kt:282-286`) esegue `return if (DOMAIN_LIKE.matches(candidate)) candidate else clean(title, MAX_LABEL)`. Se `chunk.web.title` di Gemini non è un dominio puro (es. `"Firenze - Wikipedia"`, `"Notizie (ansa.it)"` o un testo arbitrario), `titleDomain` non ripiega su `GOOGLE_SEARCH` (`"Ricerca Google"`), ma riversa l'intero titolo (fino a 60 caratteri) nel campo `domain`, duplicando il titolo nel sottotitolo o esibendo testo non fidato come dominio.
- **Rimedio concreto:**
  - Richiedere `host == GROUNDING_HOST` in `AnswerSources.isGroundingRedirect` (es. `host == GROUNDING_HOST && (uri.path.orEmpty().startsWith(GROUNDING_PATH) || uri.path.isNullOrEmpty() ...)` o direttamente `host == GROUNDING_HOST`, mai `||` sul solo percorso).
  - Iniettare un predicato `internal val isRedirect: (String) -> Boolean = AnswerSources::isGroundingRedirect` nel costruttore `internal` di `WebSourceResolver` per i test su `127.0.0.1`, senza indebolire la regola di produzione.
  - In `titleDomain`, restituire un valore solo se corrisponde a `DOMAIN_LIKE` (ed è diverso da `GROUNDING_HOST`; opzionalmente estraendo un dominio pulito da suffissi/parentesi se ben formato) e restituire `null` in tutti gli altri casi, così `AnswerSources.web` ripieghi su `"Ricerca Google"`.
  - Aggiungere prove mirate in `AnswerSourcesTest` per host terzo con `/grounding-api-redirect/` (deve risultare `isGroundingRedirect == false` e mantenere l'host reale) e per `chunk.web.title` non-dominio.

### B-2 · `ReceiptActions.openSource` e `ReceiptActions.openPlace` si fidano di `appPackage` riletto da `runs.groupsJson` senza verificare il catalogo attuale firmato (`MountedCatalog`)
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/receipts/ReceiptActions.kt:99, 117-120, 129-132`
  - `docs/piano-4.0/F7a-brief.md:25` (e `docs/piano-4.0/F7a-report.md` § 4.5)
- **Causa concreta:** In `open(receipt)` (riga 99), il pacchetto di destinazione viene giustamente risolto dal catalogo vivo verificato per firma (`registry.catalog.value.toolApp(row.toolName)?.packageName`). Al contrario, `openSource(source)` (righe 117–118) e `openPlace(place)` (righe 129–131) accettano qualunque `source.appPackage` / `place.appPackage` deserializzato da `runs.groupsJson` su disco dopo il solo controllo sintattico `SafeSourceUri::isPackageName`, senza controllare `registry.catalog.value.connectedPackages`. Se un'app collegata (o una sua build `.debug`) viene disinstallata e rimpiazzata da un'app non fidata con lo stesso package name e firma diversa, `MountedCatalog` la esclude subito, ma il tocco su una fonte o una cartolina salvata in cronologia continua a inviare `ACTION_VIEW` (con deep link ed eventuali ID di entità) o `getLaunchIntentForPackage` al pacchetto sostitutivo non firmato. Questo viola il vincolo di `F7a-brief.md` § 1.2 («`verifiedPackage` viene solo dal catalogo collegato verificato per firma (`MountedCatalog.rawSets` / `ConnectedApp`) oppure dalle sorgenti di sistema note»).
- **Rimedio concreto:**
  - In `ReceiptActions.openSource` (ramo `null`), verificare `val verified = source.appPackage?.takeIf { SafeSourceUri.isPackageName(it) && it in registry.catalog.value.connectedPackages }`; se `null`, restituire `"Apertura non disponibile per questa fonte"`.
  - In `ReceiptActions.openPlace`, verificare `val verified = place.appPackage?.takeIf { SafeSourceUri.isPackageName(it) && it in registry.catalog.value.connectedPackages }` prima di tentare `SafeSourceUri.deepLinkIntent(place.openUri, verified)`; se l'app non è più nel catalogo firmato, il metodo ripiega già su `SafeSourceUri.geoIntent(place.lat, place.lon)`.
  - Aggiungere test in `ReceiptActionsOpenTest` per pacchetto presente su disco ma assente dal catalogo corrente.

### B-3 · `AssistantEngine.kt:806-807` spegne `webSearchViaProvider` su Groq quando `modelPolicy != null`: Groq `P-41` (`browser_search`) è inattivo in chat/pop-up e il copione `fonti` fallisce senza rete
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/AssistantEngine.kt:806-807`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/DispatchAudit.kt:54`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/runtime/RuntimeBudgetCoordinator.kt:304-311`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/web/WebTools.kt:98-113`
  - `engine/engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/GroqProvider.kt:20-21, 57`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt:1141-1144`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionController.kt:381-382`
  - `app/src/diProva/kotlin/dev/pampa/pampai/prova/CopioneReceiver.kt:114, 137` e `ScriptedProvider.kt:247-248`
- **Causa concreta:** Tanto `ChatViewModel.send()` quanto `SessionController` passano sempre un `request.modelPolicy` non nullo (`ModelSelection.state.value.selected(...)`, che in assenza di scelta manuale ripiega su `ModelPolicy(ExactModel(firstProvider, ...))`). In `AssistantEngine.kt:806-807`:
  `webSearchViaProvider = remote.isEnabled(PampaiFlags.WebSearch) && pampaiSettings.current().webSearchViaProvider && (request.modelPolicy == null || first.provider.id != ProviderId.GROQ)`
  Poiché Groq è sia il primo provider predefinito sia `FAKE_PROVIDER` di `CopioneReceiver`:
  1. **Copione `fonti` rotto end-to-end in chat e nel pop-up:** con `copione fonti` attivo senza chiavi reali, `first.provider.id == ProviderId.GROQ` e `request.modelPolicy != null` → `webSearchViaProvider` è `false` → `CercaWebTool.kt:98` salta `ready.provider.complete(..., webSearch = true)` → `ScriptedProvider.FONTI_CITATIONS` (`wikipedia.org`, redirect Gemini `ansa.it`, `openfreemap.org`) non vengono **mai** prodotte e `CercaWebTool` ripiega su `duckDuckGo("Firenze", ctx)`, tentando la rete reale e fallendo offline con 0 fonti. `CopioneFontiTest` non ha intercettato il bug perché invoca `ScriptedProvider` direttamente senza passare da `AssistantEngine`.
  2. **Groq `P-41` (`browser_search`) mai eseguito in chat/pop-up:** anche per utenti reali su Groq (incluso chi seleziona `openai/gpt-oss-120b`), la ricerca del provider non viene mai chiamata e ripiega sempre su DuckDuckGo.
- **Rimedio concreto:** Non è sufficiente togliere `first.provider.id != ProviderId.GROQ` da `AssistantEngine.kt:807`: su Groq reale con un modello chat diverso da `GroqProvider.SEARCH_MODEL` (`"openai/gpt-oss-120b"`), `GroqProvider.effectiveRequest` riscrive `model = SEARCH_MODEL`, che oggi fa fallire `DispatchAudit.kt:54` (`IllegalStateException`, non catturata da `CercaWebTool`) e `RuntimeBudgetCoordinator.kt:308-310` (`ProviderAdmissionDenied("MODEL_NOT_ALLOWED")`). Occorre quindi:
  - riabilitare `webSearchViaProvider` su Groq in `AssistantEngine.kt:806-807`;
  - in `DispatchAudit.kt:54` e `RuntimeBudgetCoordinator.kt:304-311`, ammettere esplicitamente `wire.model == GroqProvider.SEARCH_MODEL` solo quando `request.webSearch` / `attempt.webSearch` è `true` sullo stesso `ProviderId.GROQ` (lasciando immutato il blocco su tutte le chiamate ordinarie e mantenendo il controllo `FreeOnly`);
  - aggiungere un test d'integrazione `AssistantEngine` + `CercaWebTool` + `ScriptedProvider(Copione.FONTI)` con `modelPolicy = ModelPolicy(ExactModel(ProviderId.GROQ, ...))` che verifichi l'arrivo delle 3 fonti senza accesso di rete.

---

## 2. DA CORREGGERE

### C-1 · `AnswerEvidence(locked = true)` non isola `ToolResultCards` e, svuotando `shown.apps`, scopre le ricevute di lettura delle app collegate sul blocco schermo
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerEvidence.kt:14, 23-27`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ToolResultCards.kt:86-96`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionCard.kt:308`
- **Causa concreta:** `AnswerEvidence` calcola `shown = AnswerSources.isolate(sources, external = false, locked = locked)` (azzerando `place` e `apps`), ma poi passa comunque `receipts` a `ToolResultCards(receipts, shown.apps)` (riga 25). Quando `locked == true`, `shown.apps` è vuoto, quindi la regola di deduplica di `ToolResultCards.kt:90` (`if (appSources.any { it.system == null && it.toolName == receipt.toolName }) return false`) smette di sopprimere le ricevute di lettura con `data.title` delle app collegate (oltre a lasciare visibili ricevute di Calendario/Orologio/Fluidify e scritture di turni precedenti), in contrasto con il contratto del blocco schermo e con il KDoc di `AnswerEvidence.kt:14` («da bloccato: niente cartolina né app (solo le pagine web), anche per una risposta di prima»).
- **Rimedio concreto:** In `AnswerEvidence.kt:25`, con `locked == true` sopprimere `ToolResultCards` (`if (!locked) ToolResultCards(receipts, shown.apps)` e `covered = emptySet()`), e aggiungere una prova dedicata in `AnswerSourcesUiTest` con `locked = true`, ricevute di app/calendario e fonti web.

### C-2 · `WebSourceResolver` & `SafeFetch`: connect HTTPS bloccante fino a 12 s (ignora budget 5 s e cancellazione), `disconnect()` sul `Dispatchers.Main`, timeout per-hop, nessun controllo cicli e downgrade HTTPS→HTTP
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/sources/WebSourceResolver.kt:56-105`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/web/WebTools.kt:388-440`
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerSourcesRow.kt:141, 186-188`
- **Causa concreta:**
  1. **Connect HTTPS hardcoded a 12 s e non interrompibile:** `SafeFetch.openPinnedConnection` istanzia `PinnedSslSocketFactory` (`WebTools.kt:393, 433`), che esegue `raw.connect(InetSocketAddress(pinned, port), TIMEOUT_MILLIS)` con `TIMEOUT_MILLIS = 12_000` (ignorando `connection.connectTimeout = 5_000`). Mentre `raw.connect` è bloccato su un IP non raggiungibile, `raw` non è ancora consegnato a `HttpsURLConnection`, per cui `connection.disconnect()` in `blocking()` (`WebSourceResolver.kt:101`) non lo chiude e il `coroutineScope` rimane appeso fino a 12 s anche dopo la scadenza del timeout di 5 s o la chiusura del foglio.
  2. **`disconnect()` sul thread principale:** `AnswerSourcesSheet` chiama `opener.web(source)` nello scope Compose (`Dispatchers.Main`); in `WebSourceResolver.kt:91, 101`, `connection.disconnect()` viene eseguito fuori da `Dispatchers.IO`.
  3. **Timeout per-hop anziché residuo:** `connectTimeout` e `readTimeout` (righe 82–83) vengono impostati all'intero `timeoutMillis` su ogni salto invece che al tempo residuo fino alla scadenza complessiva.
  4. **Nessun rilevamento di redirect loop:** un ciclo `A → B → A` consuma inutilmente tutti i 6 hop prima di terminare.
  5. **Downgrade HTTPS → HTTP seguito nei salti successivi (`WebSourceResolver.kt:67`):** dopo l'URL `https://vertexaisearch...`, un rinvio verso `http://...` continua a inseguire redirect in chiaro (esposto a MITM).
  6. **Nessun cap su lunghezza `Location` prima di `URI.resolve`:** conviene rifiutare subito `target.length > SafeSourceUri.MAX_LENGTH` prima di allocare/risolvere l'`URI`.
- **Rimedio concreto:**
  - Aggiungere un parametro `connectTimeoutMillis: Int = TIMEOUT_MILLIS` a `SafeFetch.openPinnedConnection` / `PinnedSslSocketFactory` (con tracciamento e chiusura del `Socket` pendente alla cancellazione) e passargli il tempo residuo fino alla `deadline` di 5 s.
  - Eseguire `follow()` interamente dentro `withContext(Dispatchers.IO)` così `openPinnedConnection` e `disconnect()` non girino mai su `Dispatchers.Main`.
  - Aggiungere `val visited = mutableSetOf<String>()` per uscire subito sui cicli e un limite esplicito `target.length <= SafeSourceUri.MAX_LENGTH` su `Location`.
  - Su downgrade da `https` a `http`, interrompere la catena di hop lato app (restituendo il target `http://` finale se già superato il rinvio Google, oppure ripiegando sull'originale, con prova dedicata).

### C-3 · `ReceiptActions.openVerified` non prova i candidati URI successivi se il primo lancia `ActivityNotFoundException`
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/receipts/ReceiptActions.kt:151-158`
- **Causa concreta:** `candidates.firstNotNullOfOrNull { SafeSourceUri.deepLinkIntent(it, verified) }?.let { start(it, "App sorgente aperta") }?.let { return it }` seleziona solo il primo candidato sintatticamente valido (es. `card.open`). Se quell'URI non ha un'Activity corrispondente (`start` cattura `ActivityNotFoundException` e torna `null`), il metodo non tenta gli altri indirizzi di `candidates` (`entity.uri`, `source.uri`) e ripiega direttamente sul launcher generico `getLaunchIntentForPackage`, contraddicendo anche `F7a-report.md` § 2.2 («prova gli indirizzi in ordine»).
- **Rimedio concreto:** Sostituire con un ciclo sui candidati:
  `for (candidate in candidates) { SafeSourceUri.deepLinkIntent(candidate, verified)?.let { start(it, "App sorgente aperta") }?.let { return it } }`
  e coprire il ripiego al secondo candidato in `ReceiptActionsOpenTest`.

### C-4 · `SafeSourceUri`: schema maiuscolo non normalizzato sull'`Uri` dell'`Intent` e `-0.0` formattato come `"-0.000000"` in `geoUri`
- **Dove:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/sources/SafeSourceUri.kt:41-54, 61-64, 120-136, 155`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/sources/AnswerSources.kt:309`
- **Causa concreta:**
  1. `SafeSourceUri.checked` (righe 122–136) abbassa a minuscolo `uri.scheme` per controllare `SCHEME_PATTERN` e `FORBIDDEN_APP_SCHEMES`, ma restituisce l'`Uri` originale non normalizzato. Su Android il matching degli `<intent-filter>` sugli schemi è strettamente minuscolo: un indirizzo `"FluidWeather://open/oggi"` o `"HTTPS://example.com"` passa la validazione ma può fallire la risoluzione dell'`Intent` sul sistema.
  2. `SafeSourceUri.format(-0.0)` (`SafeSourceUri.kt:155`) emette `"-0.000000"` (producendo `"geo:-0.000000,11.255800?q=-0.000000,11.255800"`), e analogamente `AnswerSources.round5(-0.0)` (`AnswerSources.kt:309`) non elimina il segno negativo dallo zero.
- **Rimedio concreto:** Restituire `uri.normalizeScheme()` in `SafeSourceUri.checked` (oppure rifiutare schemi con maiuscole se non ammessi da F8.12) e normalizzare `-0.0` (`val clean = if (value == 0.0) 0.0 else value`) in `SafeSourceUri.format` e `AnswerSources.round5`. Aggiungere i relativi casi in `SafeSourceUriTest`.

### C-5 · `AnswerSourcesRow` / `AnswerSourcesSheet`: etichetta app duplicata come titolo e sottotitolo, `notice` stantio alla riapertura del foglio e secondo deep link della stessa app non raggiungibile
- **Dove:**
  - `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerSourcesRow.kt:69-74, 144-150, 168-174`
- **Causa concreta:**
  1. **Titolo e sottotitolo duplicati (righe 169–170):** `title = app.title ?: app.appLabel`, `subtitle = app.appLabel`. Quando `app.title == null` (o uguale a `app.appLabel`), la riga del foglio ripete due volte il nome dell'app.
  2. **`notice` stantio alla riapertura del foglio (righe 144–150):** `close()` cancella `job` e azzera `resolving`, ma lascia `notice` valorizzato: chiudendo e riaprendo «Fonti», ricompare l'esito del tocco precedente.
  3. **Secondo deep link della stessa app irraggiungibile senza fonti web (righe 69–74 vs `AnswerSources.kt:188`):** `AnswerSources.appSourcesOf` conserva fino a 2 URI distinti per la stessa app, ma `answerAppPills` deduplica per `appPackage ?: system` (1 pillola) e `answerSourcesPill` apre «Fonti · N» solo quando `sources.web.isNotEmpty() || pills.size > 3`; con 1 sola app che restituisce 2 URI (e 0 pagine web), il secondo URI non è raggiungibile da nessuna parte.
- **Rimedio concreto:**
  - Riga 170: `subtitle = app.appLabel.takeIf { it != (app.title ?: app.appLabel) }`.
  - Riga 148: aggiungere `notice = null` dentro `close()`.
  - Riga 74: includere `sources.apps.size > pills.size` in `answerSourcesPill` (oppure limitare esplicitamente a 1 URI per app se non si desidera aprire il foglio per due indirizzi della stessa app).

---

## 3. NOTE

### N-1 · `Icons.Rounded.AutoAwesome` residuo preesistente in `SessionSuggestions.kt:117`
- `SessionCardStepsTest.kt:134-136` verifica l'assenza di `AutoAwesome` nei 4 file `ChatMessages.kt`, `ToolResultCards.kt`, `AnswerSourcesRow.kt` e `SessionCard.kt`. Rimane un ripiego preesistente (da `.8a`, fuori diff `.7a`) in `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/session/SessionSuggestions.kt:117` quando una bolla suggerimento del pop-up non ha `foreground`. `RunSteps.kt:63` rimane correttamente relegato al solo foglio diagnostico «Dettagli» (non mostrato in chat né in `SessionCard`).

### N-2 · 28 nuovi warning Lint `LogNotTimber` da dipendenza transitiva MapLibre
- Confermato quanto annotato in `F7a-report.md` § 3.2 e § 4.8: MapLibre porta transitivamente il lint jar di Timber, accendendo warning `LogNotTimber` su file esistenti non toccati da `.7a`. Da valutare con l'orchestratore se silenziare `LogNotTimber` nella configurazione `lint` del modulo app/feature.

### N-3 · Isolamento `untrustedInput` (`isShareUnconfirmed`) in `PampaiToolContext.answerSources`
- `PampaiToolContext.kt:149-154` isola esattamente quanto richiesto da PA-21 e AI-52 (`external = fromExternalApp || surface == Surface.ASSIST`, `locked = locked`). Come difesa aggiuntiva, se in futuro uno strumento ammesso durante una condivisione non confermata (`untrustedInput == true`) dovesse emettere fonti app/luogo, oggi `answerSources` non le azzera (gli strumenti restano comunque filtrati da `ToolGuard`).

### N-4 · Precondizioni `PreRouter` per i copioni `fonti` e `luogo` sul collaudo Tab S9
- `ScriptedProvider.kt:163` risponde `"{}"` al router (`jsonSchema != null`), che ripiega sul solo gruppo `PampaiGroup.ARIA` (sufficiente per `imposta`, che sta in `ARIA`). Per `fonti` (`cerca_web`, `PampaiGroup.WEB`) e `luogo` (`posizione`, `PampaiGroup.INFO`) la domanda nel collaudo deve quindi attivare il relativo `PreRouter` (es. «Cerca Firenze» o pillola «Cerca sul web» per `fonti`; «Dove sono?» per `luogo`), altrimenti `twoRounds` risponde che lo strumento non è tra quelli offerti. Inoltre `CopionePlaceSource` (`CopioneAi.kt:107`) abilita il luogo fisso anche per `Copione.FONTI`, benché `ScriptedProvider` su `FONTI` chiami solo `cerca_web` (innocuo).

### N-5 · Rifiniture minori di UI e copertura test
- **Intestazione visiva del foglio «Fonti» (`AnswerSourcesRow.kt:152`):** `FluidGlassSheet(paneTitle = "Fonti")` imposta la semantica `paneTitle` per TalkBack (come `AnswerChipRow.kt:254`) ma non disegna un titolo visibile in cima al foglio, che apre direttamente con «App» o «Pagine web».
- **Chevron `disclosure` su ricevuta di app scollegata (`ToolResultCards.kt:148`):** per una ricevuta di scrittura di un'app successivamente disconnessa, `appSources` da `groupsJson` mostra ancora `disclosure = true`; al tocco `ReceiptActions.open` fallisce comunque in sicurezza («Apertura non disponibile per questa fonte»).
- **Estensione suite di test:** i 74 nuovi test sono sostanziali e chiari, ma vanno completati con le prove di regressione per **B-1**, **B-2**, **B-3**, **C-1**, **C-2**, **C-3**, **C-4** e **C-5**.

---

## 4. Esito dei punti controllati

| Area | Punto controllato | Esito | Note / riferimento |
|---|---|---|---|
| Meccanici | `HEAD == f7d012f5a1b20daa18bce7b5775af422c4e78df9` su `f12/7a-ricevute-fonti` | OK | 2 commit (`84063f4a`, `f7d012f5`), working tree pulito |
| Meccanici | `git diff --check 77ee8000..f7d012f5` | OK | Exit 0, zero errori whitespace |
| Meccanici | `engine/` @ `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` pulito | OK | `git -C engine status --short` vuoto |
| Meccanici | Room v15 e `core-assistant/schemas/7.json..15.json` invariati | OK | `PAMPAI_DB_VERSION = 15` (`PampaiDatabase.kt:521`), zero diff su `schemas/` |
| Meccanici | Manifest: `ACCESS_WIFI_STATE` `tools:node="remove"` sicuro per MapLibre, zero nuovi permessi/componenti esportati | OK | AAR `org.maplibre.gl:android-sdk-opengl:13.7.1` (`classes.jar`, `ConnectivityReceiver`, `libmaplibre.so`): 0 riferimenti a `ACCESS_WIFI_STATE`/`WifiManager` |
| Meccanici | Isolamento `:core-assistant` (zero Compose/`engine-ui`/`engine-map`/`engine-ai-ui`) | OK | Verificato su `core-assistant/src/main/kotlin` e `build.gradle`; `engine.properties` e `settings.gradle` allineati |
| Meccanici | `PA-03` (`strictToolExecution = true`) e `PromptBuilder.buildSystem` (0 nuovi gettoni) | OK | `AssistantEngine.kt:1022,1851`, `AssistExecutor.kt:392`; `prompt/` invariato |
| Meccanici | Tutti i nuovi `@Test` `< 50` caratteri | OK | 74/74 nuovi `@Test`, lunghezza massima **39 caratteri** (`EngineModulesAlignmentTest.kt:33`), 100 % ASCII |
| Sicurezza | `SafeSourceUri` edge case RFC-3986 / `android.net.Uri` / `geo:` | DA CORREGGERE | Schemi vietati, `%00`/`%0A`/`%0D`/`\p{Cc}`/`\p{Cf}`, `@`/userInfo, IPv6, porte, `NaN`/`Infinity`/`0,0` solidi; da sistemare `normalizeScheme()` e `-0.0` (**C-4**) |
| Sicurezza | `ReceiptActions.open` / `openSource` / `openPlace` / `openVerified` | BLOCCANTE | `open(receipt)` verifica `MountedCatalog`; `openSource`/`openPlace` si fidano di `appPackage` su disco (**B-2**); `openVerified` non prova il 2° candidato URI su `ActivityNotFoundException` (**C-3**) |
| Persistenza | `ReceiptCodec` (`ToolCard`), `ConversationsRepository` (`groupsJson`, legacy, `copyBranch`, `dayLimitedBefore`) | OK | Decode fail-closed, retrocompatibile, `copyBranch` e `dayLimitedBefore` preservano `sources` e `card` |
| Web / SSRF | `WebSourceResolver` & `SafeFetch.openPinnedConnection` | DA CORREGGERE | SSRF per-hop e pinning DNS/SNI presenti, ma connect HTTPS fisso a 12 s non interrompibile, `disconnect()` su Main, budget per-hop, no loop-check, downgrade HTTPS→HTTP (**C-2**) |
| Web / Fonti | `AnswerSources` (`isGroundingRedirect`, `titleDomain`), `CercaWebTool` (`P-41`), `LeggiPaginaTool`, `WikipediaTool` | BLOCCANTE | `LeggiPaginaTool` (`doc.location()` post-redirect) e `WikipediaTool` OK; `isGroundingRedirect` con `||` e `titleDomain` (**B-1**); Groq `P-41` spento da `AssistantEngine.kt:807` (**B-3**) |
| Privacy | Isolamento AI-52 / PA-21 (`FromApps` / `Surface.ASSIST`) e `locked` | DA CORREGGERE | Salvataggio `PampaiToolContext.answerSources` OK (nota **N-3**); in UI `AnswerEvidence(locked = true)` lascia visibili/scopre ricevute in `ToolResultCards` (**C-1**) |
| Mappa | `AnswerMapPostcard`, `PosizioneTool`, `ProvaPlaceSource`, R7-C2, `FluidMapLicenses` | OK | Zero coordinate in log/eccezioni/TalkBack; `ProvaPlaceSource` inattivo al 100 % in `release`; errori GPS/permessi puliti; `FluidMapLicenses` in `SettingsRoute.kt:255` |
| UI Fluid | Ordine § `.6`, zero `RunSteps` visibile, `FluidAssistantReasoning` nel pop-up, zero hardcoded/ripple, `reducedMotion`, TalkBack | DA CORREGGERE | Ordine e componenti Fluid conformi (nota **N-1** su `SessionSuggestions.kt:117` preesistente); da sistemare duplicato app, `notice` stantio e 2° URI in `AnswerSourcesSheet` (**C-5**) |
| R8 | Compatibilità `@Serializable` (`GroupsJson`, `WebSource`, `AppSourceRef`, `PlacePin`) | OK | Consumer rules Kotlinx Serialization 1.6.3 + MapLibre + `serializer()` diretti in `ConversationsRepository.kt:1680-1682` |
| Copioni | `imposta`, `fonti`, `luogo` (`app/src/diProva`, zero codice in `release`) | BLOCCANTE | 100 % confinati in `app/src/diProva`; `imposta` e `luogo` coerenti (nota **N-4**); `fonti` rotto offline per **B-3** |

**Dichiarazione:** `Gradle NV · dispositivo NV`
