# Report — F12.pampai.7b · Le schede intelligenti, e «Oggi»

- **Ramo:** `f12/7b-schede-oggi` (worktree `D:\t3-worktrees\pampai\f12-7b`, base `dabab407`).
- **Engine:** intatto su **Fluid Engine `v4.0.0-r39.1`** (`034738700`, aggiornato da R39 `d5aacc8d` dopo chiusura `REGGE` di Tappa 3; `git -C engine status --short` vuoto, 0 file modificati dentro `engine/`).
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

---

## Tappa 2 (`:feature-assistant`) — Viste Fluid Engine delle schede intelligenti e integrazione in `AnswerEvidence`

### 1. Commit

| Commit | Contenuto |
|--------|-----------|
| `402e62bf` | `feat(F12.7b): viste Fluid Engine per tutte le schede intelligenti e integrazione in AnswerEvidence` |
| `99b45e02` | `fix(F12.7b): ordine parametro modifier in SmartCardView e SmartCardBody per lint Compose` |
| `41ecd4bc` | `docs(F12.7b): aggiungi report Tappa 2 in F7b-report.md` |
| `2e77f9e2` | `fix(F12.7b): chiudi i 9 rilievi della prima revisione Tappa 2` |
| *(commit del presente aggiornamento)* | `docs(F12.7b): chiudi Tappa 2 (REGGE seconda revisione) in F7b-report.md` |

### 2. File creati e modificati

**Nuovi (produzione, `:feature-assistant`):**
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/SmartCardView.kt` — contenitore unico `SmartCardView(selected, modifier, compact)` su `FluidCard(glass = true)` (vetro solo sul contenitore esterno, mai all'interno), nessuna `contentDescription` esterna che oscuri i dettagli fusi per TalkBack, intestazione cliccabile separata (`48.dp` `fluidRowPressable`) sulle card con grafico (`WeatherHours` esteso, `WeatherNowcast`) così i grafici mantengono il proprio nodo TalkBack e i propri gesti; `smartCardOpenTarget` con precedenza app ponte su `SYSTEM_CLOCK`/`SYSTEM_FLUIDIFY`, nessun fallback `Receipt` (zero mutazioni Room, `CalendarDay` mai apribile), reset `notice = null` prima di rilanciare `openAction`, avvisi in `LiveRegionMode.Polite`, `CustomAccessibilityAction` e `formatTimerEndBadge` (futuro vs scaduto).
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/WeatherSmartCards.kt` — tutte le 8 viste `weather/*` (`WeatherNow`, `WeatherDay`, `WeatherWeek`, `WeatherHours` con `FluidLineChart(fill = false, startAtZero = false)` in esteso e fascia oraria + `"+N altre ore"` in `compact`, `WeatherAlert`, `WeatherWindow`, `WeatherTrip`, `WeatherNowcast` con `FluidBarChart`, `bucketNowcast` a conservazione del picco fino a 180 campioni, `peakFloat` coerente con `FluidBarChart` e formato `< 0,1 mm/h` per piogge lievi).
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/SchoolSmartCards.kt` — tutte le 5 viste `school/*` (`SchoolGrade`, `SchoolAverage`, `SchoolAgenda`, `SchoolTimetable`, `SchoolNotice`).
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/DeviceAndMediaSmartCards.kt` — le 11 viste restanti piu' `PlaceCard` (`BusDepartures` con `FluidStatusBadge(label, color)` WCAG-safe, testo `"In tempo reale"` + `FluidLiveDot(..., contentDescription = null)`, `CalendarEvent`, `CalendarDay`, `ClockAlarm`, `ClockTimer` con stato futuro/scaduto senza ticker, `MusicTrack`/`MusicQueue`/`MusicPlaylist`, `FileConverted` senza sotto-controlli cliccabili annidati = 1 sola fermata TalkBack, `StoreApp` con `FluidProgressBar`, `GalleryMedia` con `FluidStatusBadge("Preferito")` e icona `contentDescription = null`, `PlaceCard` senza coordinate grezze).

**Modificati (produzione, `:feature-assistant`):**
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerEvidence.kt` — integrazione `SmartCardSelector.select(receipts, shown, locked = locked, external = false)` nell'ordine fisso `AnswerMapPostcard` → `SmartCardView(compact = compact)` → `ToolResultCards(visibleReceipts, shown.apps)` → `AnswerSourcesRow(shown, coveredTools, coveredSources = coveredSources)` sia per chat (`compact = false`) sia per pop-up `SessionCard` (`compact = true`).
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/AnswerSourcesRow.kt` — aggiunto parametro retrocompatibile `coveredSources: Set<AppSourceRef> = emptySet()` in `answerAppPills`, `answerSourcesPill` e `AnswerSourcesRow` così la scheda principale non duplica la pillola della propria app ma lascia visibile `«Fonti · N»` quando la stessa app porta più deep link distinti.

**Nuovi (prove, `:feature-assistant`):**
- `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/SmartCardsUiTest.kt` (14 test) — copertura di tutte le 24 viste visibili + `PlaceCard` diretta/deduplicata, albero semantico **unito** (`useUnmergedTree = false`) su `WeatherNow`/`BusDepartures`/`GalleryMedia`/`FileConverted` (1 sola fermata cliccabile)/`WeatherHours` (header separato + asse Y senza `0°`)/`CalendarDay` non cliccabile, multi-app, multi-URI stesso tool (`Fonti · 2`), scrittura vs lettura coperta, `CalendarDay` con `entities` reali, precedenza bridge vs sistema, pioggia lieve + `1e-50 → 0f`, timer scaduto/futuro, reset `notice`, `compact = true` su tutte le viste compatte, `SessionCard(..., locked = true)`, scala 200% e movimento ridotto.
- `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/SmartCardsScreenshotsTest.kt` (4 test Roborazzi opzionali con `-Pscreenshots`).

### 3. Percorso TDD, controllo visivo e revisioni indipendenti (stato finale: `REGGE` su `2e77f9e2`)

1. **Baseline rossa TDD (`f12-7b-t2-red-run`, exit 1, 62 s):** 10/10 falliti sullo stub → implementazione `402e62bf` + `99b45e02` → `SmartCardsUiTest` 11/11, Roborazzi 4/4, `:feature-assistant` 1.007/1.007.
2. **Prima revisione indipendente (su `41ecd4bc`):** esito `NON REGGE` con 9 rilievi (2 bloccanti su TalkBack/`FileConverted`/grafici e `CalendarDay`/Room; 3 importanti su precedenza app ponte, multi-URI in `AnswerEvidence`/`AnswerSourcesRow` e `fill = false` in `WeatherHours`; 4 minori su pioggia lieve, timer scaduto, reset `notice` / `"+N altre ore"` e buchi nei test).
3. **Baseline rossa dei 9 rilievi (`f12-7b-t2-rev1-red`, exit 1, 47 s):** tutte e 3 le nuove/estese prove viste cadere rosse su `41ecd4bc` → correzioni in `2e77f9e2` → **32/32** verdi (`f12-7b-t2-rev1-green3`, exit 0, 46 s).
4. **Verifica finale completa dopo l'ultimo commit di codice (`2e77f9e2`, XML/lint freschi):**

| Verifica | Lotto `gradle-slots` | Esito XML / Lint |
|---|---|---|
| `:feature-assistant:testDebugUnitTest --rerun` | `f12-7b-t2-rev1-full-lint` | **PASS** (407 s) — **123 suite XML fresche, 1.010 test, 0 fallimenti, 0 errori, 0 saltati** |
| — di cui `SmartCardsUiTest` | `f12-7b-t2-rev1-full-lint` | **14/14** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `AnswerOrderTest` | `f12-7b-t2-rev1-full-lint` | **6/6** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `AnswerSourcesUiTest` | `f12-7b-t2-rev1-full-lint` | **12/12** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `AnswerMapPostcardTest` | `f12-7b-t2-rev1-full-lint` | **4/4** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `SessionCardStepsTest` | `f12-7b-t2-rev1-full-lint` | **4/4** (0 fallimenti, 0 errori, 0 saltati) |
| `:feature-assistant:lintDebug` | `f12-7b-t2-rev1-full-lint` | **PASS** — **0 errori**, **0 avvisi nei file toccati** (39 avvisi preesistenti nel modulo) |
| `:app:testDebugUnitTest --tests '*DataStartupWiringTest' --rerun` | `f12-7b-t2-rev1-full-lint` | **PASS** — **9/9** (0 fallimenti, 0 errori, 0 saltati) |
| `git diff --check 8e46ab27..HEAD` | locale | **PASS** — 0 problemi di spaziatura/fine riga |

5. **Seconda revisione indipendente (su `2e77f9e2`):** esito **`REGGE`** — tutti e 9 i rilievi chiusi, 0 regressioni, 3 note minori non bloccanti (finestra 23:50–23:59 del test timer, ripetizione cosmetica `sizeText` in `FileConverted`, anno su timer di anni precedenti) da rifinire in Tappa 3.

### 4. Fallimenti incontrati e correzioni

- **`f12-7b-t2-red` (compilazione test, exit 1):** `exclude "**/*Screenshots*"` in un KDoc di `SmartCardsScreenshotsTest.kt` chiudeva prematuramente il commento `*/`, e `SemanticsProperties.CustomActions` in `SmartCardsUiTest.kt` andava importato come `SemanticsActions.CustomActions`. Entrambi corretti prima del run rosso `f12-7b-t2-red-run`.
- **`f12-7b-t2-green` (compilazione produzione, exit 1):** smart-cast Kotlin cross-modulo su proprieta' nullable di `SmartCard` proveniente da `:core-assistant` (`delayMinutes`, `endDate`, `from`, `to`, `time`, `endTime`); risolto con `val` locali in `WeatherSmartCards.kt` e `DeviceAndMediaSmartCards.kt`.
- **`f12-7b-t2-cards-shots` (compilazione test, exit 1):** import duplicato `CompletableDeferred` in `SmartCardsUiTest.kt`; rimosso.
- **`f12-7b-t2-lint` (avvisi lint, exit 0 con 2 warning nei file toccati):** `ModifierParameter` in `SmartCardView` e `SmartCardBody` (`modifier: Modifier = Modifier` dopo `compact: Boolean = false`). Corretto in `99b45e02` e riverificato con `f12-7b-t2-lint2` (0 avvisi nei file toccati).
- **`f12-7b-t2-final-tests` (crash transitorio JVM, exit 1):** `EXCEPTION_ACCESS_VIOLATION` in `jvm.dll` (OpenJDK 17 C2 JIT) su `Gradle Test Executor 3`; rimossi i file di dump `hs_err_pid111200.log`/`replay_pid111200.log` dal worktree e rilanciata con successo la suite completa in `f12-7b-t2-final-tests2` (123/123 suite, 1.007/1.007 PASS).

### 5. Scostamenti motivati

- **Ordine parametro `modifier` in `SmartCardView` e `SmartCardBody`:** `modifier: Modifier = Modifier` e' stato posto come primo parametro opzionale prima di `compact: Boolean = false` per rispettare la regola Compose Lint `ModifierParameter` (0 avvisi nuovi nei file toccati); tutti i chiamanti usano parametri nominali (`compact = ...`).
- **Icone `FluidIcons` realmente disponibili in R39:** `engine-ui` R39 non espone `DirectionsBus`, `Alarm` o `Timer`; si sono usati solo glifi reali verificati in `engine/engine-ui/.../icons/` (`Schedule`, `NotificationsActive`, `LocationOn`, `WbSunny`, `Cloud`, `Bolt`, `Warning`, `Map`, `School`, `Checklist`, `Campaign`, `CalendarMonth`, `Event`, `MusicNote`, `FormatListBulleted`, `Convert`, `Apps`, `Download`, `SystemUpdateAlt`, `CheckCircle`, `Error`, `VideoFile`, `Image`, `PhotoLibrary`, `Filled.Favorite`, `ChevronRight`).
- **Badge voto `SchoolGrade`:** `FluidToneTile` vincola il contenuto interno a `19.dp * scale`, tagliando etichette larghe come `"8½"` o `"10 e lode"`; per `SchoolGrade` si usa un `Box` con `ContinuousCornerShape(FluidRadius.Control)` e colori semantici `fluidToneColor(gradeTone)` (`container` / `onContainer`) senza vetro.
- **Nessun PNG committato in git:** i 4 screenshot generati con `-Pscreenshots` sono stati salvati in `D:/pampai-build/f12-7b/feature-assistant/screenshots` tramite `SCREENSHOT_DIR` così il repository rimane pulito.

### 6. Difetti dell'engine trovati

Nessuno. `engine/` resta intatto su `d5aacc8d`.

### 7. Dove attaccare per primi in revisione

1. **`smartCardOpenTarget` e gestione del tocco (`SmartCardView.kt:91-262`):** verificare l'allineamento con `ReceiptActions.openSource`/`openPlace`/`open`, la ri-validazione `SafeSourceUri.deepLink` sui pacchetti ponte, il comportamento non cliccabile di `CalendarDay` senza singolo evento, e la guardia anti-doppio tocco (`opening`).
2. **Interazione `FluidFileTile` / `FluidFileChip` dentro `FluidCard` cliccabile (`DeviceAndMediaSmartCards.kt:640-672`):** verificare che il doppio `onClick` (card esterna + tile/chip interno legati allo stesso `openAction` con guardia `opening`) si comporti in modo coerente anche con TalkBack.
3. **Deduplica ricevute e pillole in `AnswerEvidence.kt:29-58`:** verificare che le scritture (`isWrite = true`) non vengano mai nascoste da `ToolResultCards`, che le letture coperte scompaiano solo per `operationId`, e che `covered` non nasconda mai deep link diversi o altre app in risposte multi-app.
4. **Resa a 200% e grafici (`WeatherSmartCards.kt`, `SchoolSmartCards.kt`, `DeviceAndMediaSmartCards.kt`):** verificare `bucketNowcast` fino a 180 campioni (conservazione del picco e `emptyText` con serie tutta a 0), leggibilita' dei colori in Liquid/Classic × Chiaro/Scuro e impilamento con `isLargeFontScale()`.
5. **`ClockTimer` (`DeviceAndMediaSmartCards.kt:417-460`):** verificare l'assenza di coroutine/ticker continui che possano bloccare `waitForIdle()` nei test Compose.

### 8. Cosa non e' stato verificato (fuori ambito Tappa 2)

- `TodayStrip`, collegamento a `ChatViewModel` / `ChatEmptyPage`, interruttori Impostazioni «Oggi», `assembleDebug` / `assembleProva`, `verificaMetodiDex*` e `:app:lintDebug` (Tappa 3).

### 9. Risorse restituite

- Coda `gradle-slots` libera (Posto 1 e Posto 2 liberi, coda vuota).
- Nessun dispositivo o emulatore acquisito; nessun PNG/dump temporaneo nel repository; nessun push effettuato.

---

## Tappa 3 (`:feature-assistant` + verifica finale 3 moduli) — Striscia «Oggi» in `ChatEmptyPage`, Impostazioni «Oggi» e ritocchi Tappa 2

### 1. Commit

| Commit | Contenuto |
|--------|-----------|
| `9176ed4a` | `feat(F12.7b): striscia Oggi in ChatEmptyPage, interruttori Impostazioni e ritocchi Tappa 2` |
| *(commit del presente aggiornamento)* | `docs(F12.7b): aggiungi report Tappa 3 e verifica finale in F7b-report.md` |

### 2. File creati e modificati

**Nuovi (produzione, `:feature-assistant`):**
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/TodayStrip.kt` — striscia adattiva «Oggi» (`TODAY_STRIP_TAG = "today-strip"`, `todayTileTag(section) = "today-tile-$section"`): intestazione `FluidSectionHeader("Oggi")` (`semantics { heading() }`), impilamento verticale a `fontScale >= 1.5f`, griglia a 2 colonne su schermi larghi (`>= 540.dp`, 2–4 tessere) e fila orizzontale scorrevole su telefono (~`224.dp`), `FluidCard(glass = true, onClick = ..., animateContent = !reducedMotion, animatePress = !reducedMotion)` senza `contentDescription` esterna né sui glifi/`FluidLiveDot` interni e con `CustomAccessibilityAction("Chiedi ad Aria: ${tile.openPrompt}")`; rese compatte dedicate per `WeatherNow`, `BusDepartures` (con `FluidStatusBadge(dep.line, color)` WCAG-safe e `FluidLiveDot(contentDescription = null)` + `"In tempo reale"`), `CalendarDay` e `SchoolAgenda`, più ripiego pulito `SmartCardBody(..., compact = true)`.

**Modificati (produzione, `:feature-assistant`):**
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatViewModel.kt` — iniezione pigra `todayBriefing: dagger.Lazy<TodayBriefing>? = null` nel costruttore Hilt (e costruttore interno di test), esposizione `today: StateFlow<TodaySnapshot>` e `todaySections: StateFlow<Set<String>>`, metodo `refreshToday(locked, temporary, force)` con contatore generazionale `AtomicLong`, cancellazione del `Job` in volo, guardia sia sui parametri sia su `temporaryNext.value || state.value.conversation?.temporary == true` (0 chiamate su `locked || temporary`, nessuna corsa stale), e azzeramento immediato in `newTemporaryConversation()`.
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatRoute.kt` — integrazione in `ChatEmptyPage`: raccolta `today`/`todaySections`, `LaunchedEffect(locked, state.temporary, todaySections, domains, state.conversation?.id, resumeTick)` con refresh su `ON_RESUME` successivi al primo montaggio, `showToday = state.conversation == null && !state.temporary && !locked && today.tiles.isNotEmpty()`, `EmptyGreeting(hasRecent = showRecent || showToday)` così la striscia resta sempre sopra il bordo anche senza chat recenti, e `TodayStrip` tra `EmptyGreeting` e `notice`/`RecentChats`.
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsViewModel.kt` — `todayLock = Mutex()` e `setTodaySection(section, enabled): Job` serializzato su `PampaiSettingsStore` (ignora sezioni fuori da `TODAY_SECTIONS`).
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/AssistantSettingsItems.kt` — aggiunta in `SettingsPage.ACTIONS` (dopo `aria-actions-note`) di `today-settings-header` («Schermata iniziale · Oggi»), `today-settings` (`TodaySettingsGroup` in `FluidListGroup(glass = true)` con 4 `FluidToggleRow` nell'ordine `TODAY_SECTIONS`, tag `today-toggle-<section>`) e `today-settings-note` (`TODAY_SETTINGS_FOOTNOTE`).
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/settings/SettingsDirectory.kt` — aggiunta `TODAY_SETTINGS_WORDS` (`"oggi schermata iniziale meteo trasporti calendario scuola home riepilogo"`) alla voce `"azioni"` e aggiornamento conciso del sommario.
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/DeviceAndMediaSmartCards.kt` — ritocco Tappa 2: in `FileConvertedCardBody` rimossa `sizeText` dal sottotitolo (resta solo nel `FluidStatusBadge`, `operationId` nel sottotitolo) così TalkBack legge la dimensione una sola volta.
- `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/SmartCardView.kt` — ritocco Tappa 2: in `formatTimerEndBadge`, quando `endZdt.year != nowZdt.year` e lo scarto supera 180 giorni, usa `"d MMM yyyy"` mantenendo `"d MMM"` a cavallo del 31 dic / 1 gen.

**Nuovi e aggiornati (prove, `:feature-assistant`):**
- `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/TodayStripTest.kt` (7 test) — default (`meteo`+`trasporti`, mai `calendario`/`scuola`), `TodaySettingsGroup` + persistenza reale `PampaiSettingsStore` + ricerca `SettingsDirectory`, `locked = true` e `temporary = true` via UI `ChatEmptyPage` con 0 chiamate e blocco corse in volo (`NonCancellable`), tocco + TalkBack fuso (`useUnmergedTree = false`) + `CustomAccessibilityAction`, scala 200% + movimento ridotto + `EmptyGreeting` visibile senza chat recenti, tablet `w840dp` e 0 dipendenze/chiamate `AiOrchestrator`/`ProviderFactory`.
- `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/ChatVmFixture.kt` — parametri opzionali retrocompatibili `todayBriefing`, `registryHolder`, `pampaiStoreOverride`.
- `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/chat/cards/SmartCardsUiTest.kt` — ritocco Tappa 2: `"Fine alle"` → `"Fine"` (zero fragilità 23:50–23:59), asserzioni deterministiche su `formatTimerEndBadge` (stesso giorno, mezzanotte, Capodanno, anno precedente >180 giorni) e verifica unicità dimensione TalkBack su `FileConverted`.

### 3. Percorso TDD e verifiche finali complete su `9176ed4a`

1. **Baseline rossa TDD (`f12-7b-t3-red2`, exit 1, 160 s):** su stub iniziali **21 test eseguiti, 9 falliti** — **7/7** `TodayStripTest` falliti + **2/2** nuove asserzioni `SmartCardsUiTest` (`over180DaysPrevYear` e unicità dimensione `FileConverted`) fallite.
2. **Passaggio a verde mirato (`f12-7b-t3-green2`, exit 0, 53 s) e pre-commit (`f12-7b-t3-precommit2`, exit 0, 136 s):** **21/21 PASS** (`TodayStripTest` 7/7 + `SmartCardsUiTest` 14/14). Durante il rafforzamento del test `temporary = true` via UI `ChatEmptyPage` (`f12-7b-t3-precommit`), è emersa e chiusa subito una corsa reale sul fotogramma 0 prima della prima emissione di `ChatViewModel.state` (`refreshToday` ora controlla anche `temporaryNext.value` e `state.value.conversation?.temporary`).
3. **Suite completa sui 3 moduli (`--rerun` su ciascun task, XML freschi):**

| Verifica | Lotto `gradle-slots` | Esito XML / Report |
|---|---|---|
| `:app:testDebugUnitTest --rerun` | `f12-7b-t3-full-tests` | **PASS** — **25 suite XML, 202 test, 0 fallimenti, 0 errori, 0 saltati** |
| — di cui `DataStartupWiringTest` | `f12-7b-t3-full-tests` | **9/9** (0 fallimenti, 0 errori, 0 saltati) |
| `:core-assistant:testDebugUnitTest --rerun` | `f12-7b-t3-full-tests` | **PASS** — **196 suite XML, 1.752 test, 0 fallimenti, 0 errori, 0 saltati** |
| — di cui `PromptTokenBudgetTest` / `StrictToolExecutionTest` | `f12-7b-t3-full-tests` | **2/2** e **5/5** (0 fallimenti, 0 errori, 0 saltati) |
| — di cui `SmartCardCatalogTest` / `LocalToolCardsTest` / `TodayBriefingTest` | `f12-7b-t3-full-tests` | **6/6**, **9/9**, **10/10** |
| `:feature-assistant:testDebugUnitTest --rerun` | `f12-7b-t3-full-tests` | **PASS** — **124 suite XML, 1.017 test, 0 fallimenti, 0 errori, 0 saltati** |
| — di cui `TodayStripTest` / `SmartCardsUiTest` / `EmptyPageTest` | `f12-7b-t3-full-tests` | **7/7**, **14/14**, **73/73** |
| — di cui `AnswerOrderTest` / `FollowUpSettingsTest` / `SettingsHubTest` | `f12-7b-t3-full-tests` | **6/6**, **3/3**, **6/6** |
| **Totale 3 moduli** | `f12-7b-t3-full-tests` (377 s) | **PASS** — **345 suite XML, 2.971 test, 0 fallimenti, 0 errori, 0 saltati** |

4. **Lint completo sui 3 moduli (`f12-7b-t3-full-lint`, exit 0, 48 s):**

| Modulo | Errori | Avvisi totali (preesistenti) | Avvisi nuovi sui file di `.7b` |
|---|---:|---:|---:|
| `:app:lintDebug` | **0** | 41 (+ 1 hint) | **0** |
| `:core-assistant:lintDebug` | **0** | 46 | **0** |
| `:feature-assistant:lintDebug` | **0** | 39 (+ 2 hint) | **0** |

5. **APK `debug` + `prova` (R8 + `lintVitalProva`) e verifica metodi DEX (`f12-7b-t3-apk-dex`, exit 0, 438 s):**

| Artefatto / Verifica | Risultato |
|---|---|
| `D:\pampai-build\f12-7b\app\outputs\apk\debug\app-debug.apk` | **187.944.621 byte** · SHA-256 `A17EA0DE167B6123038227B9905BD19EDE6106180C327D2EB85230B1209BD015` |
| `D:\pampai-build\f12-7b\app\outputs\apk\prova\app-prova.apk` | **66.016.378 byte** · SHA-256 `32DEAA584765AD9882007A34F803B8484CD7BC216B6A169BED1CADA84D7DE3B6` · `jarsigner -verify`: **`jar verified.`** · `lintVitalProva`: **PASS** |
| `verificaMetodiDexDebug` (`debug.txt`) | Metodo più grande totale: **28.949** unità (`FPREngine.<clinit>`, soglia **60.000**); più grande `dev.pampa.*`: **11.529** unità (`PampaiDatabase_Impl.onValidateSchema`, soglia **20.000**) |
| `verificaMetodiDexProva` (`prova.txt`) | Metodo più grande totale: **11.580** unità (`AiOrchestrator.askInternal`, soglia **60.000**); più grande `dev.pampa.*`: **6.334** unità (`ResearchRunner.runTranche`, soglia **20.000**) |

### 4. Fallimenti incontrati e correzioni

- **`f12-7b-t3-red` (exit 1, 12 s):** lanciato con CWD fuori dal worktree (`C:\VibeCoded Projects\PampAI`) → `this and base files have different roots`. Rilanciato dal worktree `D:\t3-worktrees\pampai\f12-7b` in `f12-7b-t3-red2`.
- **`f12-7b-t3-green` (exit 1, 151 s):** 106/108 verdi; due dettagli nei nuovi test: (1) `2_097_152L` formattato decimale SI è `2,1 MB` (`formatByteSize`), corretto il matcher in `SmartCardsUiTest`; (2) al 200% dentro `verticalScroll` su `h860dp` le tessere fuori viewport avevano `boundsInRoot` ritagliato a zero, verificato ora con coordinate non ritagliate (`positionInRoot`/`size`) + `performScrollTo()` in `TodayStripTest`.
- **`f12-7b-t3-precommit` (exit 1, 135 s):** estendendo `TodayStripTest` al montaggio UI di `ChatEmptyPage` con `temporary = true`, è emerso che al frame 0 `ChatViewModel.state` emette `ChatUiState(temporary = false)` prima di riflettere `temporaryNext.value = true`. Chiuso in `ChatViewModel.refreshToday` controllando `temporary || temporaryNext.value || state.value.conversation?.temporary == true` + azzeramento in `newTemporaryConversation()`; subito verde in `f12-7b-t3-precommit2`.

### 5. Scostamenti motivati

- **Soglia griglia tablet in `TodayStrip.kt` (`maxWidth >= 540.dp`):** `ChatRoute` racchiude il corpo in `PampaiReadingWidth = 600.dp` con `horizontalPadding = 24.dp`, quindi su tablet `w840dp` la larghezza interna disponibile è ~`552.dp`–`600.dp`. La soglia `540.dp` garantisce la griglia pulita a 2 colonne sia dentro `FluidScreen` sia a schermo intero, lasciando la fila orizzontale scorrevole (`224.dp`) su tutti i telefoni (`<= 420.dp`).
- **Refresh su `ON_RESUME` successivi al primo montaggio in `ChatEmptyPage`:** un `resumeTick` incrementato dal secondo `ON_RESUME` consente di recepire subito un permesso Calendario appena concesso o un cambio di consenso ClasseViva al ritorno dalle Impostazioni di sistema, senza mai duplicare la lettura al primo montaggio (e con cache 5 min in `TodayBriefing` a costo zero se nulla è cambiato).

### 6. Difetti dell'engine trovati

Nessuno. `engine/` resta intatto su `d5aacc8d`.

### 7. Dove attaccare per primi in revisione (Tappa 3)

1. **`ChatViewModel.refreshToday` e `newTemporaryConversation` (`ChatViewModel.kt:380-425, 1851-1855`):** verificare la protezione contro le corse (`todayGeneration` + cancellazione `todayJob`), il controllo `temporary || temporaryNext.value || state.value.conversation?.temporary == true` sul frame 0 e l'iniezione pigra `dagger.Lazy<TodayBriefing>? = null`.
2. **`ChatEmptyPage` (`ChatRoute.kt:880-924`):** verificare `showToday`, il passaggio `hasRecent = showRecent || showToday` a `EmptyGreeting`, la chiave di `LaunchedEffect` e il comportamento di `resumedOnce`/`resumeTick` su `ON_RESUME`.
3. **`TodayStrip.kt`:** verificare conformità Fluid Engine (solo `glass = true` su `FluidCard` esterna, zero `RoundedCornerShape`/`fontSize` manuali, `FluidStatusBadge(dep.line, color)` WCAG-safe, `LocalFluidMotionPolicy`), TalkBack fuso senza `contentDescription` oscuranti e layout a 200% / tablet / telefono stretto.
4. **Impostazioni «Oggi» (`AssistantSettingsViewModel.kt`, `AssistantSettingsItems.kt`, `SettingsDirectory.kt`):** verificare serializzazione `todayLock = Mutex()`, filtro `section in TODAY_SECTIONS`, ordine/testi/tag delle 4 `FluidToggleRow` e copertura ricerca `TODAY_SETTINGS_WORDS`.
5. **Ritocchi Tappa 2 (`DeviceAndMediaSmartCards.kt`, `SmartCardView.kt`, `SmartCardsUiTest.kt`):** verificare assenza di ripetizione `sizeText` in `FileConvertedCardBody` e soglia `> 180` giorni su anno diverso in `formatTimerEndBadge`.

---

## Chiusura revisione Tappa 3 (`REGGE`, 2º giro) e adozione Fluid Engine `v4.0.0-r39.1` (`034738700`)

### 1. Commit aggiuntivi (`c203edc0..HEAD`)

| Commit | Contenuto |
|--------|-----------|
| `e396b390` | `fix(F12.7b): chiudi i 5 rilievi della 1a revisione di Tappa 3` (`ChatViewModel.kt`, `ChatRoute.kt`, `TodayStrip.kt`, `TodayStripTest.kt`) |
| `4a98881e` | `Test: attendi cancelAndJoin prima di db.close in TakenBackTest ed EmptyPageTest` (cherry-pick identico di `8543a967` da `.27a` per eliminare la corsa preesistente di teardown) |
| `57584021` | `chore(engine): adotta Fluid Engine v4.0.0-r39.1 (034738700)` |
| *(commit del presente aggiornamento)* | `docs(F12.7b): chiudi Tappa 3 (REGGE 2º giro) e adozione R39.1 in F7b-report.md` |

### 2. Chiusura dei 5 rilievi della 1ª revisione di Tappa 3 (`e396b390`)

1. **[Bloccante] Fotogramma 0 su chat temporanea/esistente già attiva:** esposto `activeChatId` (`runtime.activeConversationId`) in `ChatViewModel` e `ChatEmptyPage`, estesa guardia in `refreshToday` e in pubblicazione (`runtime.activeConversationId.value == null && state.value.conversation == null && !temporaryNext.value`), e aggiunto `clearToday()` all'ingresso di `openConversation(...)`.
2. **[Importante] Potatura immediata tessere personali spente:** `todaySections: StateFlow<Set<String>?>` (iniziale `null`, `SharingStarted.Eagerly`) pota subito `_today` via `.onEach { _today.update { it.filterSections(sections) } }`, oltre alla potatura sincrona e all'uscita anticipata su `sections.isEmpty()` in `refreshToday` e al filtraggio alla pubblicazione.
3. **[Importante] Etichetta `"In tempo reale"` e riga bus su telefono:** tessera telefono portata a `256.dp` (con clamp `(maxWidth - 24.dp).coerceAtLeast(180.dp)`), `etaRow` in `labelLarge` tabulare (`!largeType`), `"In tempo reale"` su riga dedicata a piena larghezza interna con `maxLines = 1, overflow = TextOverflow.Ellipsis`.
4. **[Minore] Zero doppio caricamento a freddo:** `todaySections` iniziale `null` trattiene `refreshToday(false, false)` fino alla prima emissione reale di DataStore senza mai bloccare `locked`/`temporary`.
5. **[Minore] Copertura e dettagli:** aggiunte 3 nuove prove in `TodayStripTest.kt` (totale **10/10**, viste cadere **3/10 rosse** in `f12-7b-t3-rev1-red` prima delle correzioni e **10/10 verdi** in `f12-7b-t3-rev1-green2`): `activeTemporaryConversationFrameZeroMakesZeroTodayCallsAndOpenCancelsInFlight`, `disablingPersonalSectionPrunesTileImmediatelyWhileReloadSuspendsAndNoColdDoubleLoad`, `onResumeRefreshesCalendarHeadingIsSetAndBusLiveLabelFitsPhoneTile` (con misura `TextLayoutResult` e verifica `SemanticsProperties.Heading`); sistemata indentazione `TodayCalendarBody` e aggiunto `overflow = TextOverflow.Ellipsis` + `widthIn(max = 112.dp)` su `timeText`.

- **Seconda revisione indipendente (Gemini 4 Neon `xhigh` su `4a98881e`):** esito **`REGGE`** — tutti e 5 i rilievi chiusi, 0 regressioni, 0 nuovi difetti, tutti gli invarianti confermati.

### 3. Verifica completa su Fluid Engine `v4.0.0-r39.1` (`57584021`, `-Ppampai.buildRoot=D:/pampai-build/f12-7b`)

| Verifica | Lotto `gradle-slots` | Esito XML / Artefatti |
|---|---|---|
| `:app:testDebugUnitTest --rerun` | `f12-7b-r391-suite-3mod` | **PASS** — **25 suite XML, 202 test, 0 fallimenti, 0 errori, 0 saltati** (`DataStartupWiringTest` 9/9) |
| `:core-assistant:testDebugUnitTest --rerun` | `f12-7b-r391-suite-3mod` | **PASS** — **196 suite XML, 1.752 test, 0 fallimenti, 0 errori, 0 saltati** |
| `:feature-assistant:testDebugUnitTest --rerun` | `f12-7b-r391-feat-lint` | **PASS** — **124 suite XML, 1.020 test, 0 fallimenti, 0 errori, 0 saltati** (`TodayStripTest` 10/10; nota: nella corsa parallela iniziale `f12-7b-r391-suite-3mod` si era verificato 1 timing flake preesistente sul doppio tocco in `ChatShareTest`, subito rientrato verde 5/5 in `f12-7b-r391-feat-lint`) |
| **Totale 3 moduli (`--rerun`)** | `f12-7b-r391-suite-3mod` + `f12-7b-r391-feat-lint` | **PASS** — **345 suite XML, 2.974 test, 0 fallimenti, 0 errori, 0 saltati** |
| `lintDebug` 3 moduli | `f12-7b-r391-feat-lint` | **PASS** — **0 errori, 0 avvisi nuovi** (`:app` 41/1, `:core-assistant` 46/0, `:feature-assistant` 39/2) |
| `app-debug.apk` + `verificaMetodiDexDebug` | `f12-7b-r391-apks` (exit 0) | **PASS** — **203.135.935 byte**, SHA-256 `8b4db14ad759f1a47c84c8145124cbe4b3426e4c0ba39600c2578ac42c27816f`; DEX max totale **28.949** (soglia 60.000), max `dev.pampa` **11.529** (soglia 20.000) |
| `app-prova.apk` + `lintVitalProva` + `verificaMetodiDexProva` | `f12-7b-r391-apks` (exit 0, 7m 19s) | **PASS** — **66.016.382 byte**, SHA-256 **`3fc3893bc18deab9f3a1d4a2d519b1bce79e5cc716d7a303d9f9538090b7d51e`**; `jarsigner -verify`: **`jar verified.`**; `lintVitalProva`: **PASS**; DEX max totale **11.580** (soglia 60.000), max `dev.pampa` **6.334** (soglia 20.000) |

---

## Riepilogo finale del ramo `f12/7b-schede-oggi`

- **Base:** `dabab407` → **Ultimo commit di codice/engine:** `57584021` (Tappa 1 `REGGE`, Tappa 2 `REGGE`, Tappa 3 `REGGE`, Fluid Engine **`v4.0.0-r39.1`** `034738700`).
- **Invarianti verificati su `57584021`:**
  - `git diff --check dabab407..HEAD`: **exit 0** (0 problemi);
  - `engine/`: **0 file modificati dentro il sottomodulo**, puntatore pulito su **`v4.0.0-r39.1`** (`034738700`);
  - `core-assistant/schemas/`: **0 file modificati** (Room ferma a **v17**);
  - Manifest `:app`: **0 file manifest toccati**, **0 nuovi permessi** Android;
  - File `.27a` e `SettingsRoute.kt`: **0 file toccati**; `git merge-tree` fra `f12/27a-modifica-foto` e `f12/7b-schede-oggi` chiude con **0 conflitti** (`exit 0`);
  - `:core-assistant`: **0 dipendenze Compose/UI**; `strictToolExecution = true` invariato; 0 testi nuovi nel prompt;
  - Suite completa 3 moduli (`--rerun`): **345 XML, 2.974 test, 0 fallimenti, 0 errori, 0 saltati**;
  - Lint 3 moduli + `lintVitalProva`: **0 errori, 0 avvisi nuovi**;
  - APK `debug` + `prova` (R8) + `verificaMetodiDex*` su R39.1: **tutti verdi** ben sotto le soglie;
  - **Risorse restituite:** coda `gradle-slots` libera, nessun dispositivo toccato, nessun push effettuato.
