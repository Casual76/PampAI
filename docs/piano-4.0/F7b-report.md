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
| `e3eeb75e` | `docs(F12.7b): aggiungi report Tappa 1 in F7b-report.md` |
| `a8b87779` | `fix(F12.7b): chiudi i 7 rilievi della prima revisione Tappa 1` |
| *(commit del presente aggiornamento)* | `docs(F12.7b): chiudi Tappa 1 (REGGE seconda revisione) in F7b-report.md` |

### 2. File creati e modificati

**Nuovi (produzione, `:core-assistant`):**
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/cards/SmartCard.kt` — `sealed interface SmartCard` per tutte le **25 viste** v1 di `ToolCard.supportedCapabilities.views` (+ `MusicTrackRef`).
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/cards/SmartCardCatalog.kt` — `supportedViews` derivato dalla tabella parser, `parse(card, referenceTimeMillis)` fail-closed con `card.validated()`, `optText` fail-closed su campi opzionali presenti ma invalidi/solo `\p{Cf}` e `artworkUrl` rifiutato da `SafeSourceUri.web`, pulizia testi via `AnswerSources.clean(..., max)` rispettando le lunghezze di contratto (fino a 255/2048 senza troncamenti precoci), finitezza/range dei numeri, `SafeSourceUri.validCoordinates` per `places/place`, e calcolo deterministico di `ClockTimer.endsAtMillis`.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/cards/SmartCardSelector.kt` — `SelectedSmartCard` e regola della scheda unica (`locked || external -> null`; ignora `!settled`, `ToolOutcome.ERROR`, schede invalide; deduplica `places/place` quando `sources.place != null`; priorita' `WeatherAlert (3) > scrittura confermata (2) > lettura (1)` con ultimo vincitore a parita'; `appPackage`/`appLabel` solo da `sources.apps` con `system` sconosciuto fail-closed, mapping di sistema fissi, o match verificato su `operation.source`/URI `open` univoco senza euristica prefisso; `openUri` solo via `SafeSourceUri.deepLink` o `AnswerSources.calendarEventUri`).
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/today/TodayBriefing.kt` — motore «Oggi» senza modello (`@Singleton`, zero dipendenze da `AiOrchestrator`/`ProviderFactory`/`PampaiDatabase`, `dagger.Lazy<ResearchForeground>`), `locked || temporary -> TodaySnapshot.EMPTY` con 0 chiamate, solo strumenti di sola lettura verificati anche contro `ProvaWrites.groupWrites` e `SourceBridgePolicy.actionFor`, accettati solo esiti `COMPLETED`/`PARTIAL` con `error == null`, timeout 2.500 ms per fonte, isolamento errori, finestra calendario estesa per eventi `allDay` UTC in tutti i fusi orari, `scuola` solo su `registro_dati` con `authorizedRead` + verifica `turn.privateTurn`, cache 5 min protetta da `Mutex` con lettura `todaySections` dentro il lock e invalidazione su `(sections, connectedPackages, todayIsoDate, calendarPermissionGranted, schoolPolicyEpoch)` + `TurnPrivacy.check(refresh = false)`.

**Modificati (produzione, `:core-assistant`):**
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/research/ResearchForeground.kt` — aggiunta `internal suspend fun policyEpoch(): Long` per invalidare subito la cache calda di «Oggi» al cambio consenso ClasseViva.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/PampaiToolContext.kt` — aggiunta factory `internal fun readOnlyForToday(...)` con azioni spente e conferme sempre rifiutate, senza richiedere Room/provider/memoria; firma e comportamento del costruttore pubblico invariati al 100%.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/device/CalendarTools.kt` — overload `CalendarAccess.instances(context, from, to, query)`, helper `buildCalendarDayCard` (con filtro `allDay` in `ZoneOffset.UTC` sul giorno richiesto) / `buildCalendarEventCard`, emissione `calendar/day` e `calendar/event` in `EventiCalendarioTool` con `ToolOutput.text` invariato.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/receipts/CalendarReceipts.kt` — emissione `calendar/event` validata in `CalendarReceipts.verify` quando `!deleted && outcome == COMPLETED` e `TITLE` + `DTSTART` sono presenti; testo e ricevute invariati.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/device/ClockTools.kt` — emissione `clock/alarm` validata in `SvegliaCreaTool` (con calcolo della prossima occorrenza da `ctx.nowDateTime` + `repeatDays`) e `SvegliaProssimaTool`, con `ToolOutput.text` invariato.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/receipts/ClockReceipts.kt` — emissione `clock/timer` validata in `ClockReceipts.timer`, con testo/data/sources invariati.
- `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/music/MusicTools.kt` — emissione `music/track` (`MusicaAdessoTool`), `music/queue` (`MusicaCodaTool`, rispettando `trackRequired` senza campi extra in `next`) e `music/playlist` (`PlaylistBraniTool`), con `ToolOutput.text` invariato.

**Nuovi (prove, `:core-assistant` — 25 test complessivi):**
- `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/cards/SmartCardCatalogTest.kt` (6 test)
- `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/cards/LocalToolCardsTest.kt` (9 test)
- `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/today/TodayBriefingTest.kt` (10 test)

### 3. Percorso TDD e revisioni indipendenti (stato finale: `REGGE` su `a8b87779`)

1. **Baseline rossa iniziale (`f12-7b-t1-red-run`, exit 1):** 20/20 falliti -> implementazione `53441e71` -> 20/20 verdi -> 1.747/1.747 in `:core-assistant`.
2. **Prima revisione indipendente (su `53441e71`):** esito `NON REGGE` con 7 rilievi (2 bloccanti su `ToolOutcome.UNCERTAIN`/cache e `loadSchool`/`CancellationException`/`privateTurn`, 2 importanti su `optText` fail-closed e `SmartCardSelector` `system`/prefisso, 3 minori su `ProvaWrites.groupWrites`/`SourceBridgePolicy`, `allDay` UTC e `CacheKey`/`policyEpoch`).
3. **Baseline rossa dei 7 rilievi (`f12-7b-t1-rev1-red`, exit 1):** tutti e 7 i nuovi test/asserzioni di riproduzione visti cadere rossi sul codice di `53441e71` -> correzioni in `a8b87779` -> **25/25** verdi (`f12-7b-t1-rev1-green2`, exit 0, 45 s).
4. **Suite completa + Lint + Wiring su `a8b87779` (`--rerun`, XML freschi):**

| Verifica | Lotto `gradle-slots` | Esito XML / Lint |
|---|---|---|
| `:core-assistant:testDebugUnitTest --rerun` | `f12-7b-t1-rev1-full-lint` | **PASS** — **196 suite, 1.752 test, 0 fallimenti, 0 errori, 0 saltati** |
| — di cui `SmartCardCatalogTest` | `f12-7b-t1-rev1-full-lint` | **6/6** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `LocalToolCardsTest` | `f12-7b-t1-rev1-full-lint` | **9/9** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `TodayBriefingTest` | `f12-7b-t1-rev1-full-lint` | **10/10** (0 fallimenti, 0 errori, 0 saltati) |
| `:core-assistant:lintDebug` | `f12-7b-t1-rev1-full-lint` | **PASS** — **0 errori**, **0 avvisi nuovi** nei file toccati (46 avvisi preesistenti nel modulo) |
| `:app:testDebugUnitTest --tests '*DataStartupWiringTest' --rerun` | `f12-7b-t1-rev1-full-lint` | **PASS** — **9/9** (0 fallimenti, 0 errori, 0 saltati) |
| `git diff --check dabab407..HEAD` | locale | **PASS** — 0 problemi di spaziatura/fine riga |

5. **Seconda revisione indipendente (su `a8b87779`):** esito **`REGGE`** — tutti e 7 i rilievi chiusi, 0 regressioni, tutti gli invarianti verificati.

### 4. Fallimenti incontrati e correzioni

- **`f12-7b-t1-red` (prima compilazione test, exit 1):** 3 errori di compilazione nei nuovi file di test:
  1. `LocalToolCardsTest.kt:278`: `put(...)` usato al posto di `add(...)` dentro `buildJsonArray`;
  2. `LocalToolCardsTest.kt:300`: `ShadowAlarmManager.setAlarmClock` e' `protected` in Robolectric 4.17 -> sostituito con `alarmManager.setAlarmClock(...)`;
  3. `TodayBriefingTest.kt:304`: `RemoteAvailability.AVAILABLE` inesistente -> corretto in `RemoteAvailability.INSTALLED_OK`.
  Tutti e 3 corretti prima del run rosso `f12-7b-t1-red-run`. Nessun fallimento successivo su codice di produzione o test esistenti.

### 5. Scostamenti motivati

- **`PampaiToolContext.readOnlyForToday(...)`:** per eseguire `RemoteTool<PampaiToolContext>` da `TodayBriefing` senza iniettare dipendenze Room (`MemoryRepository`, `ConversationsRepository`, `ReminderRepository`, `UsageRepository`) e preservare `DataStartupWiringTest`, il costruttore primario e' stato reso `private` con lambda provider mantenendo identica al 100% la firma del costruttore pubblico esistente.
- **`TodayBriefing.loadSchool` esclusivamente su `registro_dati` con `TurnPrivacy` reale:** in `SourceBridgePolicy` / `ResearchReadPolicy` (`ResearchTransport.kt:67`), il canale protetto di ClasseViva (`SourceBridgeCalls` -> `TurnPrivacy.read`) ammette in lettura solo `registro_dati` con scope salvato (`account`/`studente`/`anno`/`sezione = "agenda"`). `loadSchool` cattura sempre `TurnPrivacy` (`captureTurn("che compiti ho per domani?", query = null, includeProfile = false)`), verifica `turn.requiresPrivacyFence`, seleziona l'`authorizedRead` tramite `fg.select(...)` (propagando `CancellationException` e isolando `ResearchUnavailable`), invoca solo `registro_dati` dentro `withContext(turn)`, verifica `turn.privateTurn` e `turn.check(refresh = false)` così il controllo privacy non è mai un no-op. La cache tiene traccia di `schoolPolicyEpoch` e `schoolTurn`, invalidandosi subito sia su revoca/esclusione sia su nuova concessione del consenso ClasseViva.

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
