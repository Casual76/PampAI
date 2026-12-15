# Verifica indipendente Giro 2 · `F12.pampai.7a — Ricevute semplici, fonti apribili, cartolina mappa e fonti del web (B7, P-41)`

- **Revisore:** verifica indipendente (Giro 2, sola lettura su codice, test, manifest, dipendenze e configurazione)
- **Modalità:** **Gradle NV · dispositivo NV** (nessun build, nessun test eseguito, nessun emulatore/dispositivo/adb, nessuna lettura di `local.properties`)
- **Worktree:** `D:\t3-worktrees\pampai\f12-7a` (ramo `f12/7a-ricevute-fonti`)
- **Delta Giro 1 → 2:** `f7d012f5..4bf21251` (22 file, +549/−62; 21 file di codice/test/doc escluso `F7a-verifica1-neon.md`)
- **Delta intero:** `77ee8000..4bf21251` (49 file, +4193/−92)
- **HEAD verificato:** `4bf21251d1b9ef2e5cdae84ebd577b7e2d9a6f71`
- **Engine verificato:** `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` (pulito)

## Verdetto

**`SI UNISCE`**

Tutti i controlli meccanici sono verdi e **tutti i rilievi del Giro 1** (`B-1`, `B-2`, `B-3`, `C-1`, `C-2`, `C-3`, `C-4`, `C-5`, oltre alle note `N-2` e `N-3`) risultano chiusi sul codice con prove di regressione dedicate (+12 nuovi `@Test`, per un totale di 86 nuovi `@Test` tutti sotto i 50 caratteri). Il delta `f7d012f5..4bf21251` è chirurgico e non introduce regressioni né impatta l'isolamento dei moduli, lo schema Room v15, `PA-03` o il bilancio gettoni di `PromptBuilder.buildSystem`.

---

## 1. Controlli meccanici

| Controllo | Esito | Evidenza |
|---|---|---|
| `HEAD == 4bf21251d1b9ef2e5cdae84ebd577b7e2d9a6f71` su `f12/7a-ricevute-fonti` | OK | 3 commit (`84063f4a`, `f7d012f5`, `4bf21251`), working tree pulito prima della scrittura del verbale |
| `git diff --check f7d012f5..4bf21251` | OK | Exit 0, zero errori whitespace |
| `git diff --check 77ee8000..4bf21251` | OK | Exit 0, zero errori whitespace |
| `engine/` @ `2f13ea06dbc5c6c8df4698e2e7cc7b3566fdca45` pulito | OK | `git -C engine rev-parse HEAD` esatto, `git -C engine status --short` vuoto |
| Room v15 e `core-assistant/schemas/7.json..15.json` invariati | OK | `PAMPAI_DB_VERSION = 15` (`PampaiDatabase.kt:521`), `git diff --name-only 77ee8000..4bf21251 -- core-assistant/schemas/` vuoto |
| Zero import Compose / `engine-ui` / `engine-map` / `engine-ai-ui` in `:core-assistant` | OK | Zero `import` in `core-assistant/src/main` (solo menzioni in commenti/KDoc); `core-assistant/build.gradle` invariato |
| `PA-03` e `PromptBuilder.buildSystem` intatti | OK | `strictToolExecution = true` in `AssistantEngine.kt:1023,1852` e `AssistExecutor.kt:392`; zero diff su `prompt/` e `AssistExecutor` |
| Tutti gli 86 nuovi `@Test` `< 50` caratteri | OK | 86/86 nuovi `@Test` su `77ee8000..4bf21251`, lunghezza massima **39 caratteri**, 0 `>= 50`, 100 % ASCII |

---

## 2. Chiusura punto per punto dei rilievi Giro 1 (`F7a-verifica1-neon.md`)

| ID | Stato | Verifica sul codice (`4bf21251`) | Prove di regressione |
|---|---|---|---|
| **B-1** | **CHIUSO** | `AnswerSources.isGroundingRedirect` (`AnswerSources.kt:122-125`) controlla esclusivamente `uri.host?.lowercase(Locale.ROOT) == GROUNDING_HOST` (rimosso `GROUNDING_PATH` e qualunque `||` sul percorso). `WebSourceResolver` (`WebSourceResolver.kt:34-40`) espone `isRedirect` solo nel costruttore `internal`, mentre `@Inject constructor()` fissa `AnswerSources::isGroundingRedirect`. `AnswerSources.titleDomain` (`AnswerSources.kt:280-284`) restituisce `candidate.takeIf { DOMAIN_LIKE.matches(it) }` (escluso `GROUNDING_HOST`), così i titoli liberi ripiegano su `"Ricerca Google"` in `domain` preservando `cleanTitle` in `title`. | `AnswerSourcesTest.thirdPartyRedirectPathIsNotGrounding`, `AnswerSourcesTest.nonDomainGeminiTitleFallsBackToGoogle` (+ terza citazione corretta su `vertexaisearch.cloud.google.com`); `WebSourceResolverTest.thirdPartyRedirectPathNeverProbes`, `WebSourceResolverTest.realGuardBlocksTheLocalNetwork` (con `localRedirect` esplicito). |
| **B-2** | **CHIUSO** | `ReceiptActions.openSource` (`ReceiptActions.kt:117-120`) e `ReceiptActions.openPlace` (`ReceiptActions.kt:130-134`) filtrano `appPackage` con `SafeSourceUri.isPackageName(it) && it in registry.catalog.value.connectedPackages`. Un pacchetto persistito in `groupsJson` ma assente dal catalogo vivo verificato per firma viene rifiutato in `openSource` (`"Apertura non disponibile per questa fonte"`) e ripiega su `geo:` senza `setPackage` in `openPlace`. | `ReceiptActionsOpenTest.disconnectedPackageSourceIsRefused` (copre sia `openSource` sia `openPlace` con `RegistryHolder(PampaiVariant.Release)` vuoto). |
| **B-3** | **CHIUSO** | `AssistantEngine.kt:808` ripristina `webSearchViaProvider = remote.isEnabled(PampaiFlags.WebSearch) && pampaiSettings.current().webSearchViaProvider` senza escludere Groq. `DispatchAudit.kt:54-56` ammette `wire.model == GroqProvider.SEARCH_MODEL` **solo** se `request.webSearch && wire.provider == ProviderId.GROQ && policy?.identity?.provider == ProviderId.GROQ`. `RuntimeBudgetCoordinator.kt:304-312` applica l'identica eccezione ristretta (`attempt.webSearch && wire.provider == ProviderId.GROQ && identity.provider == ProviderId.GROQ && model == GroqProvider.SEARCH_MODEL`), mantenendo intatto il rifiuto `MODEL_NOT_ALLOWED` su `webSearch == false` e il controllo `checkFreeOnly`. | `ForceWebSearchTest.groqWebSearchWorksWithModelPolicy` (end-to-end `AssistantEngine` + `DispatchAudit` + `CercaWebTool` con `ModelPolicy(ExactModel(GROQ, "llama-3.3-70b-versatile"))` e `HistoryHarness.webSearchHandler`, 3 fonti salvate); `RuntimeBudgetIntegrationTest.groqSearchModelAllowedOnlyForWebSearch` (ammissione con `webSearch = true`, rifiuto `MODEL_NOT_ALLOWED` con `webSearch = false`). |
| **C-1** | **CHIUSO** | `AnswerEvidence.kt:25-28` sopprime `ToolResultCards` quando `locked == true` (`if (!locked) ToolResultCards(receipts, shown.apps)`) e imposta `covered = emptySet()`, impedendo la visualizzazione di ricevute di lettura/scrittura di app collegate o locali sul blocco schermo e lasciando solo le fonti web. `ToolResultCards` non ha altri chiamanti fuori da `AnswerEvidence`. | `AnswerSourcesUiTest.lockedHidesReceiptsToo` (verifica assenza di mappa, ricevuta scrittura/Fluidify, ricevuta lettura app e pillole app; solo `"Fonti · 2"` web presente). |
| **C-2** | **CHIUSO** | `WebSourceResolver.kt:50-52` esegue `withTimeoutOrNull(timeoutMillis) { follow(original) }` interamente dentro `withContext(Dispatchers.IO)` (nessun `openPinnedConnection` o `disconnect()` su `Dispatchers.Main`). `follow` calcola `deadlineNanos`, passa il tempo residuo `remainingMillis` a `connectTimeout`, `readTimeout` e `SafeFetch.openPinnedConnection(..., connectTimeoutMillis, onPendingSocket)` (`WebTools.kt:388-455`), tracciando il `Socket` TCP grezzo di `PinnedSslSocketFactory` in `AtomicReference<Socket?>` e chiudendolo subito sia su `CancellationException` in `blocking()` sia in `finally` di `hop()`. Aggiunti `visited = HashSet<String>()` per interrompere i cicli al primo ritorno, controllo `it.length <= SafeSourceUri.MAX_LENGTH` su `Location` prima di `URI.resolve`, e interruzione su downgrade `https://` → `http://` previa `guard(normalizedNext)` restituendo `normalizedNext.takeUnless { isRedirect(it) }`. | `WebSourceResolverTest.redirectCycleStopsEarly` (esce dopo 2 richieste), `WebSourceResolverTest.oversizedLocationHeaderIsRefused` (1 richiesta), più le prove esistenti su timeout, cancellazione e SSRF. (Vedi nota **N2-1** sotto per il ramo downgrade TLS.) |
| **C-3** | **CHIUSO** | `ReceiptActions.openVerified` (`ReceiptActions.kt:153-160`) itera tutti i candidati URI con `for (candidate in candidates)` e passa al candidato successivo se `start()` ritorna `null` (`ActivityNotFoundException` o `SecurityException`), prima di ripiegare su `getLaunchIntentForPackage`. | `ReceiptActionsOpenTest.secondDeepLinkCandidateRunsOnFallback` (`card.open` senza Activity → apre `entity.uri` con `checkActivities(true)`). |
| **C-4** | **CHIUSO** | `SafeSourceUri.checked` (`SafeSourceUri.kt:136`) restituisce `uri.normalizeScheme()` (schema sempre minuscolo per il matching `<intent-filter>`). `SafeSourceUri.format` (`SafeSourceUri.kt:155-158`) e `AnswerSources.round5` (`AnswerSources.kt:307-310`) normalizzano `-0.0` a `0.0`. | `SafeSourceUriTest.schemesNormalizeAndMinusZeroIsClean` (`FluidWeather://`, `HTTPS://`, `geoUri(-0.0, 11.2558)`). |
| **C-5** | **CHIUSO** | `AnswerSourcesRow.kt:172-175` imposta `subtitle = app.appLabel.takeIf { it != rowTitle }` (nessuna duplicazione con `app.title == null` o uguale a `appLabel`); `close()` (`AnswerSourcesRow.kt:152`) azzera `notice = null`; `answerSourcesPill` (`AnswerSourcesRow.kt:73-77`) include `visibleApps.size > pills.size`, mostrando «Fonti · N» anche per 2 URI distinti della stessa app senza fonti web. | `AnswerSourcesUiTest.sheetDedupsAppLabelAndClearsNotice` (verifica pillola «Fonti · 2» con 2 URI della stessa app, conteggio esatto 3 occorrenze di `"Meteo di prova"`, azzeramento di `"App aperta"` dopo chiusura e riapertura). |
| **N-2** | **CHIUSO** | `app/build.gradle:156-159` aggiunge `lint { disable 'LogNotTimber' }` con commento esplicativo (tutti i 28 warning transitivi di MapLibre/Timber riguardavano sorgenti di `:app`). | Verifica statica su `app/build.gradle` e inventario file in `F7a-report.md` § 3.2. |
| **N-3** | **CHIUSO** | `PampaiToolContext.answerSources` (`PampaiToolContext.kt:153`) applica `locked = locked || untrustedInput`, estendendo l'isolamento fonti anche ai turni di condivisione non confermata. | Verifica statica su `PampaiToolContext.kt:149-154`. |

---

## 3. Verifica assenza regressioni (`f7d012f5..4bf21251`)

- **`SafeFetch.openPinnedConnection` (`WebTools.kt:388-412`):** i nuovi parametri `connectTimeoutMillis = TIMEOUT_MILLIS` e `onPendingSocket = null` hanno valori di default retrocompatibili; `SafeFetch.request` (usato da `LeggiPaginaTool`, `DuckDuckGo`, `WikipediaTool`) mantiene il comportamento invariato.
- **`DispatchAudit` e `RuntimeBudgetCoordinator`:** l'eccezione `GroqProvider.SEARCH_MODEL` è rigorosamente subordinata a tutte e quattro le condizioni contemporanee (`webSearch == true`, `wire.provider == GROQ`, `policy/identity.provider == GROQ`, `model == GroqProvider.SEARCH_MODEL`); nessuna apertura verso modelli arbitrari, provider diversi o chiamate con `webSearch == false`. Nessun test preesistente in `:core-assistant` asseriva `webSearchViaProvider == false` su Groq.
- **`HistoryHarness.kt`:** esporre `remote` come proprietà `val` e aggiungere `webSearchHandler` opzionale (`null` di default) non altera nessuno dei test esistenti che usano `HistoryHarness`.
- **UI & persistenza:** `AnswerEvidence`, `AnswerSourcesRow`, `AnswerSources`, `SafeSourceUri` e `ReceiptActions` mantengono firme e contratti di persistenza (`groupsJson`) invariati.

---

## 4. Note residue non bloccanti

- **N2-1 · Copertura unitaria del ramo downgrade HTTPS→HTTP (`WebSourceResolver.kt:88-91`):** il ramo è corretto e verificato per ispezione statica (chiama `guard(normalizedNext)` contro SSRF e restituisce `normalizedNext.takeUnless { isRedirect(it) }` senza eseguire richieste HTTP in chiaro), ma non ha una prova automatizzata dedicata in `WebSourceResolverTest` perché `TinyHttpServer` serve solo HTTP in chiaro.
- **N2-2 · Micro-valori negativi in `SafeSourceUri.format`:** `if (value == 0.0) 0.0 else value` elimina `-0.0`, mentre un valore come `-1e-7` passato direttamente a `SafeSourceUri.geoUri` verrebbe ancora formattato come `"-0.000000"` da `%.6f`; nella pratica le coordinate di `PlacePin` passano sempre da `AnswerSources.round5` prima della formattazione, quindi il caso non si presenta nei flussi reali.

---

**Dichiarazione:** `Gradle NV · dispositivo NV`
