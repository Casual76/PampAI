# Report — F12.pampai.7b · Le schede intelligenti, e «Oggi»

- **Ramo:** `f12/7b-schede-oggi` (worktree `D:\t3-worktrees\pampai\f12-7b`, base `dabab407`).
- **Engine:** intatto su R39 `d5aacc8d` (`git -C engine status --short` vuoto, 0 file modificati).
- **Room:** ferma alla **v17** (`core-assistant/schemas/` 0 file modificati).
- **Permessi:** **zero nuovi permessi** Android nel manifest.
- **`:core-assistant`:** nessuna dipendenza da Compose / `engine-ui` / `engine-map` / `engine-ai-ui`.
- **File `.27a`:** zero toccati (`CopioneAi.kt`, `ScriptedProvider.kt`, `PampaiDatabase.kt`, `UsageAmounts.kt`, `PhotoEdit*`, `AssistApps*`).
- **Prompt e strumenti:** `strictToolExecution = true` invariato, 0 testi aggiunti al prompt di sistema, 0 modifiche a `ToolOutput.text` o alle descrizioni degli strumenti esistenti.

---

## Tappa 1 (`:core-assistant`) — Catalogo schede, scheda unica, strumenti locali e motore «Oggi»

### 1. Commit

| Commit | Contenuto |
|--------|-----------|
| `53441e71` | `feat(F12.7b): catalogo schede intelligenti, scheda unica, ToolCard locali e motore Oggi` |
| *(commit del presente report)* | `docs(F12.7b): aggiungi report Tappa 1 in F7b-report.md` |

### 2. File creati e modificati

**Nuovi (produzione, `:core-assistant`):**
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/cards/SmartCard.kt` — `sealed interface SmartCard` per tutte le **25 viste** v1 di `ToolCard.supportedCapabilities.views` (+ `MusicTrackRef`).
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/cards/SmartCardCatalog.kt` — `supportedViews` derivato dalla tabella parser, `parse(card, referenceTimeMillis)` fail-closed con `card.validated()`, pulizia testi via `AnswerSources.clean(..., max)` rispettando le lunghezze di contratto (fino a 255/2048 senza troncamenti precoci), finitezza/range dei numeri, `SafeSourceUri.validCoordinates` per `places/place`, e calcolo deterministico di `ClockTimer.endsAtMillis`.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/cards/SmartCardSelector.kt` — `SelectedSmartCard` e regola della scheda unica (`locked || external -> null`; ignora `!settled`, `ToolOutcome.ERROR`, schede invalide; deduplica `places/place` quando `sources.place != null`; priorita' `WeatherAlert (3) > scrittura confermata (2) > lettura (1)` con ultimo vincitore a parita'; `appPackage`/`appLabel` solo da `sources.apps` o mapping di sistema fissi; `openUri` solo via `SafeSourceUri.deepLink` o `AnswerSources.calendarEventUri`).
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/today/TodayBriefing.kt` — motore «Oggi» senza modello (`@Singleton`, zero dipendenze da `AiOrchestrator`/`ProviderFactory`/`PampaiDatabase`, `dagger.Lazy<ResearchForeground>`), `locked || temporary -> TodaySnapshot.EMPTY` con 0 chiamate, solo strumenti `!isAction && !needsConfirmation && !longRunning`, timeout 2.500 ms per fonte, isolamento errori, cache 5 min protetta da `Mutex` con invalidazione su `(sections, connectedPackages, todayIsoDate, calendarPermissionGranted)` e verifica locale `TurnPrivacy.check(refresh = false)` per `scuola`.

**Modificati (produzione, `:core-assistant`):**
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/PampaiToolContext.kt` — aggiunta factory `internal fun readOnlyForToday(...)` con azioni spente e conferme sempre rifiutate, senza richiedere Room/provider/memoria; firma e comportamento del costruttore pubblico invariati al 100%.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/device/CalendarTools.kt` — overload `CalendarAccess.instances(context, from, to, query)`, helper `buildCalendarDayCard` / `buildCalendarEventCard`, emissione `calendar/day` e `calendar/event` in `EventiCalendarioTool` con `ToolOutput.text` invariato.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/receipts/CalendarReceipts.kt` — emissione `calendar/event` validata in `CalendarReceipts.verify` quando `!deleted && outcome == COMPLETED` e `TITLE` + `DTSTART` sono presenti; testo e ricevute invariati.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/device/ClockTools.kt` — emissione `clock/alarm` validata in `SvegliaCreaTool` (con calcolo della prossima occorrenza da `ctx.nowDateTime` + `repeatDays`) e `SvegliaProssimaTool`, con `ToolOutput.text` invariato.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/receipts/ClockReceipts.kt` — emissione `clock/timer` validata in `ClockReceipts.timer`, con testo/data/sources invariati.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/music/MusicTools.kt` — emissione `music/track` (`MusicaAdessoTool`), `music/queue` (`MusicaCodaTool`, rispettando `trackRequired` senza campi extra in `next`) e `music/playlist` (`PlaylistBraniTool`), con `ToolOutput.text` invariato.

**Nuovi (prove, `:core-assistant`):**
- `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/cards/SmartCardCatalogTest.kt` (6 test)
- `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/cards/LocalToolCardsTest.kt` (7 test)
- `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/today/TodayBriefingTest.kt` (7 test)

### 3. Percorso TDD (ogni prova vista rossa, poi verde)

1. **Baseline rossa (`f12-7b-t1-red-run`, exit 1):** con scheletri vuoti per `SmartCardCatalog`, `SmartCardSelector`, `TodayBriefing` e strumenti locali ancora privi di `ToolCard`, tutti i **20/20** test delle 3 nuove suite hanno fallito (letti dagli XML in `D:\pampai-build\f12-7b\core-assistant\test-results\testDebugUnitTest\`):
   - `SmartCardCatalogTest`: `tests=6 failures=6 errors=0 skipped=0`
   - `LocalToolCardsTest`: `tests=7 failures=7 errors=0 skipped=0`
   - `TodayBriefingTest`: `tests=7 failures=7 errors=0 skipped=0`
2. **Verifica verde mirata (`f12-7b-t1-green-3suites`, exit 0):** dopo l'implementazione completa, **20/20** verdi:
   - `SmartCardCatalogTest`: `tests=6 failures=0 errors=0 skipped=0`
   - `LocalToolCardsTest`: `tests=7 failures=0 errors=0 skipped=0`
   - `TodayBriefingTest`: `tests=7 failures=0 errors=0 skipped=0`
3. **Suite completa + Lint + Wiring (`--rerun`, XML freschi):**

| Verifica | Lotto `gradle-slots` | Esito XML / Lint |
|---|---|---|
| `:core-assistant:testDebugUnitTest --rerun` | `f12-7b-t1-core-full-lint` | **PASS** — **196 suite, 1.747 test, 0 fallimenti, 0 errori, 0 saltati** |
| — di cui `SmartCardCatalogTest` | `f12-7b-t1-core-full-lint` | **6/6** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `LocalToolCardsTest` | `f12-7b-t1-core-full-lint` | **7/7** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `TodayBriefingTest` | `f12-7b-t1-core-full-lint` | **7/7** (0 fallimenti, 0 errori, 0 saltati) |
| `:core-assistant:lintDebug` | `f12-7b-t1-core-full-lint` | **PASS** — **0 errori**, **0 avvisi nuovi** nei file toccati (46 avvisi preesistenti nel modulo) |
| `:app:testDebugUnitTest --tests '*DataStartupWiringTest' --rerun` | `f12-7b-t1-wiring-test` | **PASS** — **9/9** (0 fallimenti, 0 errori, 0 saltati) |
| `git diff --check dabab407..HEAD` | locale | **PASS** — 0 problemi di spaziatura/fine riga |

### 4. Fallimenti incontrati e correzioni

- **`f12-7b-t1-red` (prima compilazione test, exit 1):** 3 errori di compilazione nei nuovi file di test:
  1. `LocalToolCardsTest.kt:278`: `put(...)` usato al posto di `add(...)` dentro `buildJsonArray`;
  2. `LocalToolCardsTest.kt:300`: `ShadowAlarmManager.setAlarmClock` e' `protected` in Robolectric 4.17 -> sostituito con `alarmManager.setAlarmClock(...)`;
  3. `TodayBriefingTest.kt:304`: `RemoteAvailability.AVAILABLE` inesistente -> corretto in `RemoteAvailability.INSTALLED_OK`.
  Tutti e 3 corretti prima del run rosso `f12-7b-t1-red-run`. Nessun fallimento successivo su codice di produzione o test esistenti.

### 5. Scostamenti motivati

- **`PampaiToolContext.readOnlyForToday(...)`:** per eseguire `RemoteTool<PampaiToolContext>` da `TodayBriefing` senza iniettare dipendenze Room (`MemoryRepository`, `ConversationsRepository`, `ReminderRepository`, `UsageRepository`) e preservare `DataStartupWiringTest`, il costruttore primario e' stato reso `private` con lambda provider mantenendo identica al 100% la firma del costruttore pubblico esistente.
- **`TodayBriefing.loadSchool` con `registro_dati` + `compiti`:** in `SourceBridgePolicy` / `ResearchReadPolicy` (`ResearchTransport.kt:67`), il canale reale protetto di ClasseViva (`SourceBridgeCalls` -> `TurnPrivacy.read`) ammette in lettura solo `registro_dati` con scope salvato (`account`/`studente`/`anno`/`sezione = "agenda"`), mentre un catalogo che espone solo `compiti` si invoca con `{"da": todayIso, "a": tomorrowIso}`. `loadSchool` cattura sempre `TurnPrivacy` tramite `researchForeground.get().captureTurn("che compiti ho per domani?", query = null, includeProfile = false)`, verifica `turn.requiresPrivacyFence`, e dentro `withContext(turn)` usa `cv_registro_dati` con lo scope autorizzato quando presente (rispettando 100% `SourceBridgeCalls`, consensi, esclusioni `cv.agenda` e revoche), altrimenti `cv_compiti` dentro lo stesso `withContext(turn)`. Inoltre la cache salva il `TurnPrivacy` usato per `scuola` e riesegue `turn.check(refresh = false)` (solo Room locale, 0 IPC) prima di servire un hit, cosi' un `forget("cv.agenda")` o una revoca invalida subito la cache senza attendere i 5 minuti.

### 6. Difetti dell'engine trovati

Nessuno. `engine/` resta intatto su `d5aacc8d`.

### 7. Dove attaccare per primi in revisione

1. **`TodayBriefing.loadSchool` e cache (`TodayBriefing.kt:150-191, 293-353`):** verificare che (a) `TurnPrivacyInvalidated` sia catturato esplicitamente *prima* di `CancellationException` cosi' non annulla le altre fonti, (b) una revoca o esclusione `cv.agenda` invalidi la cache calda via `isTurnStillValid(turn)` senza chiamate di rete, (c) il ramo `compitiTool` non possa mai partire quando `turn.requiresPrivacyFence == false`.
2. **`SmartCardSelector.resolveApp` e `resolveOpenUri` (`SmartCardSelector.kt:79-135`):** verificare il fallback per prefisso dominio quando `AnswerSourceCollector` deduplica piu' tool della stessa app del ponte, e verificare che `StoreApp.packageName` o campi non verificati non diventino mai `appPackage` o `openUri`.
3. **`SmartCardCatalog.parse` (`SmartCardCatalog.kt`):** verificare la gestione di campi opzionali presenti ma invalidi, testi composti solo da caratteri bidi/formato (`\p{Cf}`), e la non-troncatura di `name` (255) / `title` (240) / `artworkUrl` (2048).
4. **Emissione `ToolCard` negli strumenti locali (`CalendarTools.kt`, `CalendarReceipts.kt`, `ClockTools.kt`, `MusicTools.kt`):** verificare `allDay` in UTC, `nextAlarmDate` a cavallo di giorno/settimana con `repeatDays`, e `next` di `music/queue` privo di campi extra fuori da `trackRequired`.
5. **Compatibilita' di `PampaiToolContext` (`PampaiToolContext.kt`):** verificare che nessun percorso reale chiami `readOnlyForToday` su strumenti locali che accedono a Room/HTTP/permessi (solo `RemoteTool` di sola lettura in `TodayBriefing`).

### 8. Cosa non e' stato verificato (fuori ambito Tappa 1)

- Rendering UI Compose / Fluid Engine, `AnswerEvidence`, `ToolResultCards`, golden Roborazzi e test `:feature-assistant` (Tappa 2).
- `TodayStrip`, collegamento `ChatViewModel` / `ChatEmptyPage`, interruttori Impostazioni «Oggi», `assembleDebug` / `assembleProva` / `verificaMetodiDex*` e `:app:lintDebug` / `:feature-assistant:lintDebug` (Tappa 3).

### 9. Risorse restituite

- Coda `gradle-slots` libera (tutti i lotti chiusi con `FINE` e posto rilasciato).
- Nessun dispositivo o emulatore acquisito o toccato; nessun push effettuato.
