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
