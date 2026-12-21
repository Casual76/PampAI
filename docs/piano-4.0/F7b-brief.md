# Brief — F12.pampai.7b · Le schede intelligenti, e «Oggi»

**Ramo:** `f12/7b-schede-oggi` · **Worktree:** `D:\t3-worktrees\pampai\f12-7b` · **Base:** `main@7969505a` (Engine R39 `d5aacc8d`, Room v17) · **Build root:** `-Ppampai.buildRoot=D:/pampai-build/f12-7b`.
Leggi prima `docs/piano-4.0/brief-comune.md`, `docs/piano-4.0/piano.md` (§ 3.1, § 3.3 DC-5, § 5 `.7b`), `docs/piano-4.0/esplorazione/03-piano-chat-moderna.md` (D1, D3) e `C:\VibeCoded Projects\fluid-engine\skill\fluid-engine\SKILL.md` + `references/regole.md`.

---

## 1. Obiettivo e vincoli fermi

Portare a compimento **`F12.pampai.7b`**:
1. **Catalogo completo delle schede tipizzate (`ToolCard` v1, tutte le 24 viste in 10 domini di `engine-ai/ToolCard.kt`)** con validazione fail-closed («una scheda che non si disegna non si mostra mai»), regola della **scheda unica per risposta** (scelta B del 27/11 di Alessio: al più 1 scheda principale anche con più app; il resto sono righe di fonte), e isolamento stretto (niente su `locked`, niente in «Dalle app» `external`).
2. **Emissione `ToolCard` v1 dagli strumenti locali di PampAI** (`calendar/day`, `calendar/event`, `clock/alarm`, `clock/timer`, `music/track`, `music/queue`, `music/playlist`), lasciando **immutato** `ToolOutput.text` così nessuna prova esistente né il prompt cambia.
3. **Rendering Fluid Engine** di tutte le viste in chat (`AnswerEvidence`) e in forma compatta nel pop-up (`SessionCard`), più apertura verificata al tocco tramite `ReceiptActions` / `SafeSourceUri`, accessibilità TalkBack, scala testo 200%, movimento ridotto e golden Roborazzi opzionali (Liquid/Classic × Chiaro/Scuro).
4. **Striscia «Oggi» nella pagina vuota (`ChatEmptyPage`) + interruttori in Impostazioni**, letta **senza modello (zero gettoni)** riusando le stesse viste in piccolo, con default `meteo` + `trasporti` e `calendario` + `scuola` spenti di serie, cache ~5 min (1 lettura per apertura), mai su lockscreen né in chat temporanea, rispettando `TurnPrivacy` / `SourceBridgePolicy` per ClasseViva.

### Invarianti da non violare mai
- **Room resta ferma alla v17** (`PAMPAI_DB_VERSION = 17`, 0 file modificati in `core-assistant/schemas/`): **PA-14**, un solo ramo aperto alla volta cambia lo schema (`.27a` tiene la v18).
- **`engine/` resta intatta** su `d5aacc8d` (0 file modificati in `engine/`).
- **Zero nuovi permessi Android** nel manifest unito di `:app`.
- **`:core-assistant` resta privo di Compose / `engine-ui` / `engine-map` / `engine-ai-ui`.**
- **Zero conflitti con `f12/27a-modifica-foto`:** non toccare `CopioneAi.kt`, `ScriptedProvider.kt`, `PampaiDatabase.kt`, `UsageAmounts.kt`, `UsageRoute.kt`, `PhotoEdit*`, `AssistApps*`.
- **`strictToolExecution = true` invariato** su tutti i percorsi orchestratore; **zero testi nuovi nel prompt di sistema** e nessuna modifica alle descrizioni degli strumenti.
- **Regole Fluid Engine (`references/regole.md`):** solo `ContinuousCornerShape(FluidRadius.*)` (mai `RoundedCornerShape`), colori solo da `MaterialTheme.colorScheme` e `fluidToneColors()` (unica eccezione: pillola `lineColor` di `bus/departures` con contrasto WCAG ≥ 4,5:1 calcolato sul testo della pillola), tipografia solo da `MaterialTheme.typography` e `FluidTextStyles.numeric`/`largeNumeric` (mai `fontSize` manuale), `glass = true` solo sul contenitore esterno mai sulle singole righe interne, `DataStartupWiringTest` 100% verde (dipendenze pesanti dietro `dagger.Lazy` se iniettate all'avvio).
- **Build solo tramite `gradle-slots`** (da dentro `D:\t3-worktrees\pampai\f12-7b` con `'-Ppampai.buildRoot=D:/pampai-build/f12-7b'`), mai leggere o stampare `local.properties`.

---

## 2. Le tre tappe

### Tappa 1 (`core-assistant`) — Catalogo schede, regola scheda unica, strumenti locali e motore «Oggi»

#### 2.1 Modello tipizzato e catalogo (`core-assistant/.../cards/`)
Crea il package `dev.pampa.pampai.core.assistant.cards` (codice puro Kotlin/kotlinx-serialization, zero dipendenze UI):
- **`SmartCard.kt`:** `sealed interface SmartCard` con una classe tipizzata per ciascuna delle **24 viste** di `engine-ai/.../tools/ToolCard.kt` (`domain`/`view` v1):
  - **Meteo (`weather`):**
    1. `WeatherNow` (`weather/now`): `place`, `condition`, `conditionCode`, `temperatureC`, `observedAt`, `feelsLikeC?`, `rainProbability?`
    2. `WeatherDay` (`weather/day`): `place`, `date`, `condition`, `conditionCode?`, `minC?`, `maxC?`, `rainProbability?`
    3. `WeatherWeek` (`weather/week`): `place`, `days` (2..10 giorni con `date`, `condition`, `conditionCode`, `minC`, `maxC`, `rainProbability?`)
    4. `WeatherHours` (`weather/hours`): `place`, `hours` (2..24 ore con `time`, `conditionCode`, `temperatureC`, `rainProbability?`)
    5. `WeatherAlert` (`weather/alert`): `place`, `event`, `severity` (`minor|moderate|severe|extreme`), `source`, `from?`, `to?`, `area?`
    6. `WeatherWindow` (`weather/window`): `place`, `activity`, `date`, `from`, `to`, `endDate?`, `condition?`, `conditionCode?`, `temperatureC?`, `rainProbability?`, `note?`
    7. `WeatherTrip` (`weather/trip`): `legs` (2..12 tappe con `place`, `time`, `conditionCode`, `condition?`, `temperatureC?`, `rainProbability?`), `title?`, `date?`
    8. `WeatherNowcast` (`weather/nowcast`): `place`, `from`, `stepMinutes`, `rainMmH` (2..180), `summary?`
  - **Scuola (`school`):**
    9. `SchoolGrade` (`school/grade`): `subject`, `date`, `valueLabel`, `numericValue?`, `description?`, `kind?`, `countsInAverage?`
    10. `SchoolAverage` (`school/average`): `subject`, `average`, `period?`, `gradesCount?`
    11. `SchoolAgenda` (`school/agenda`): `date`, `items` (1..12 con `title`, `kind`, `subject?`, `time?`)
    12. `SchoolTimetable` (`school/timetable`): `date`, `lessons` (1..10 con `time`, `subject`, `teacher?`, `room?`, `planned?`, `hour?`)
    13. `SchoolNotice` (`school/notice`): `title`, `date`, `sender?`, `hasAttachment?`, `read?`
  - **Trasporti (`bus`):**
    14. `BusDepartures` (`bus/departures`): `stopName`, `departures` (1..8 con `line`, `destination`, `minutes`, `source?`, `lineColor?`, `delayMinutes?`)
  - **Calendario (`calendar`):**
    15. `CalendarEvent` (`calendar/event`): `title`, `date`, `time?`, `endTime?`, `endDate?`, `place?`, `id?`
    16. `CalendarDay` (`calendar/day`): `date`, `events` (0..12 con `title`, `time?`, `endTime?`, `place?`)
  - **Orologio (`clock`):**
    17. `ClockAlarm` (`clock/alarm`): `date`, `time`, `label?`, `repeatDays`
    18. `ClockTimer` (`clock/timer`): `durationSeconds`, `label?`, `endsAtMillis: Long?` *(calcolato in modo deterministico da PampAI: `(receipt.createdAtMillis.takeIf { it > 0 } ?: receipt.updatedAtMillis) + durationSeconds * 1000L` quando disponibile > 0)*
  - **Musica (`music`):**
    19. `MusicTrack` (`music/track`): `name`, `artists`, `album?`, `durationMs?`, `artworkUrl?`
    20. `MusicQueue` (`music/queue`): `nowPlaying: MusicTrack`, `next: List<MusicTrackRef>` (0..8)
    21. `MusicPlaylist` (`music/playlist`): `name`, `trackCount`, `owner?`
  - **Luoghi (`places`):**
    22. `PlaceCard` (`places/place`): `name`, `latitude`, `longitude`, `region?` *(riconosciuto dal catalogo così non viene scartato come sconosciuto, ma nella selezione di risposta cede alla cartolina mappa `AnswerSourceSet.place` per evitare doppioni)*
  - **File, Store, Galleria (`file`, `store`, `gallery`):**
    23. `FileConverted` (`file/converted`): `name`, `format`, `sizeBytes?`, `operationId?`
    24. `StoreApp` (`store/app`): `name`, `packageName`, `version`, `channel?`, `state?`, `progress?`, `status?`
    25. `GalleryMedia` (`gallery/media`): `name`, `kind`, `takenAt?`, `width?`, `height?`, `durationMs?`, `place?`, `album?`, `favorite?`, `sizeBytes?`
    *(Totale: 25 chiavi esatte — tutte le 25 coppie in `ToolCard.kt:cardFields`, da verificare con un test automatico contro `ToolCard.supportedCapabilities.views` così nessuna vista dell'engine può mai restare scoperta!)*

- **`SmartCardCatalog.kt`:**
  - `fun parse(card: ToolCard, referenceTimeMillis: Long = 0L): SmartCard?`
  - Chiama **sempre** `card.validated() ?: return null` come primo passo (scarta versioni != 1, campi mancanti/fuori range, `artworkUrl` fuori host consentiti, indirizzi `open` non validi).
  - Ripulisce tutti i testi tramite `AnswerSources.clean(...)` e ricontrolla finitezza dei `Double`.
  - Se qualsiasi campo atteso manca o non torna: ritorna `null` (**fail-closed**, mai crash, mai scheda mezza vuota).

- **`SmartCardSelector.kt`:**
  - `data class SelectedSmartCard(val card: SmartCard, val receipt: ToolReceipt, val appPackage: String?, val appLabel: String?, val openUri: String?)`
  - `fun select(receipts: List<ToolReceipt>, sources: AnswerSourceSet, locked: Boolean = false, external: Boolean = false): SelectedSmartCard?`
  - Regole ferree:
    1. Se `locked || external` → ritorna `null`.
    2. Considera solo ricevute con `settled == true`, `result.outcome != ToolOutcome.ERROR`, `result.card != null` e `SmartCardCatalog.parse(...) != null`.
    3. Se `card is SmartCard.PlaceCard && sources.place != null` → non la seleziona come scheda duplicata (la mappa è già resa da `AnswerMapPostcard`).
    4. **Al più 1 scheda per risposta:** fra le candidate valide sceglie **una sola scheda** con priorità chiara e deterministica:
       - priorità 3: `WeatherAlert` (avviso di sicurezza/allerta meteo);
       - priorità 2: scritture confermate (`receipt.isWrite`, es. `ClockAlarm`, `ClockTimer`, `CalendarEvent`, `FileConverted`, `StoreApp`);
       - priorità 1: letture primarie;
       - a parità di priorità vince l'**ultima** ricevuta valida nell'ordine della risposta (la risposta più recente/conclusiva del turno).
    5. `appPackage` e `appLabel` provengono **esclusivamente** da `sources.apps` (catalogo verificato del ponte) o dai mapping di sistema fissi (`SYSTEM_CALENDAR` → `"Calendario"`, `SYSTEM_CLOCK` → `"Orologio"`, `SYSTEM_FLUIDIFY` → `FLUIDIFY_PACKAGE` / `"Fluidify"`). Mai un pacchetto preso da testo o dal modello.
    6. `openUri` è popolato **solo** se `validatedCard.open` supera `SafeSourceUri.deepLink(open, appPackage)` (oppure per `SYSTEM_CALENDAR` tramite `AnswerSources.calendarEventUri(card.id)`).

#### 2.2 Emissione `ToolCard` v1 dagli strumenti locali di PampAI
Aggiorna solo il campo `card = ...?.validated()` dentro `ToolResultDetails` (lasciando **identico** `ToolOutput.text`, `data`, `entities`, `sources`):
- **`CalendarTools.kt` & `CalendarReceipts.kt`:**
  - `EventiCalendarioTool`: quando `args.str("cerca") == null` e `range.start == range.endInclusive`, emette `ToolCard("calendar", "day", 1, ...)` con `date` ISO (`YYYY-MM-DD`) e `events` (fino a 12, con `title`, `time`/`endTime` `HH:mm` se non `allDay`, `place` opzionale). Quando `events.size == 1` su un intervallo più lungo (o ricerca mirata), emette `ToolCard("calendar", "event", 1, ...)`.
  - `CalendarReceipts.verify` (usato da `EventoCreaTool` / `EventoModificaTool`): quando `!deleted && outcome == COMPLETED` e i campi `TITLE` + `DTSTART` sono presenti, emette `ToolCard("calendar", "event", 1, ...)` validata.
- **`ClockTools.kt` & `ClockReceipts.kt`:**
  - `SvegliaCreaTool`: emette `ToolResultDetails(ToolOutcome.ACCEPTED, sources = [ToolSourceRef("android.clock")], card = ToolCard("clock", "alarm", 1, ...).validated())` con `date` (prossima occorrenza ISO calcolata da `ctx.nowDateTime`), `time` (`HH:mm`), `label?`, `repeatDays?` (`monday..sunday`).
  - `SvegliaProssimaTool`: quando `nextAlarmClock != null`, emette `ToolResultDetails(ToolOutcome.COMPLETED, sources = [ToolSourceRef("android.clock")], card = ToolCard("clock", "alarm", 1, ...).validated())`.
  - `ClockReceipts.timer`: aggiunge `card = ToolCard("clock", "timer", 1, ...).validated()` con `durationSeconds` e `label?`.
- **`MusicTools.kt`:**
  - `MusicaAdessoTool`: quando c'è un brano in corso, aggiunge `ToolResultDetails(ToolOutcome.COMPLETED, sources = [ToolSourceRef("fluidify")], entities = [ToolEntityRef("fluidify", "track", item.mediaId)], card = ToolCard("music", "track", 1, ...).validated())` (`artists` = `listOf(item.artist ?: "Artista sconosciuto")` o splittato se non blank; `durationMs` solo se `in 1..86_400_000L`).
  - `MusicaCodaTool`: quando `queue.isNotEmpty()`, aggiunge `ToolResultDetails(..., card = ToolCard("music", "queue", 1, ...).validated())` con `nowPlaying` + `next` (fino a 8).
  - `PlaylistBraniTool`: aggiunge `card = ToolCard("music", "playlist", 1, ...).validated()` con `name = playlist.title`, `trackCount = tracks.size`.

#### 2.3 Motore «Oggi» senza modello (`core-assistant/.../today/TodayBriefing.kt`)
- `data class TodayTile(val section: String, val card: SmartCard, val appPackage: String?, val appLabel: String, val openPrompt: String, val openUri: String?)`
- `data class TodaySnapshot(val tiles: List<TodayTile>, val loadedAtMillis: Long)` (`EMPTY`)
- `@Singleton class TodayBriefing @Inject constructor(...)` con dipendenze leggere/lazy (`@ApplicationContext Context`, `PampaiSettingsStore`, `RegistryHolder`, `dagger.Lazy<ResearchForeground>`, `clock: () -> Long` iniettabile per i test):
  - `suspend fun load(locked: Boolean, temporary: Boolean, force: Boolean = false): TodaySnapshot`
  - **Regole di sicurezza e privacy:**
    1. Se `locked || temporary` → torna subito `TodaySnapshot.EMPTY` senza leggere nessuna app né il calendario!
    2. Legge `sections = pampaiSettings.current().todaySections`. Se `sections.isEmpty()` → torna `TodaySnapshot.EMPTY`.
    3. **Cache in memoria (TTL 5 minuti = `300_000L` ms)** indicizzata per `(sections, catalog.connectedPackages, todayIsoDate)` protetta da `Mutex`: una seconda apertura entro 5 minuti restituisce lo snapshot in cache senza richiamare alcuno strumento (tranne `force = true` o cambio `todaySections`/app collegate/giorno). Se una precedente lettura ha prodotto `tiles.isEmpty()` perché le app non erano ancora montate (`connectedPackages.isEmpty()`), non blocca la lettura quando le app si montano.
    4. **Zero modello / zero gettoni:** non inietta né chiama mai `AiOrchestrator` né `ProviderFactory`.
    5. **Sola lettura ferrea:** per ogni strumento remoto invocato controlla `!tool.isAction && !tool.needsConfirmation` prima di chiamarlo; ogni chiamata ha un timeout singolo di `2_500L` ms (`withTimeoutOrNull`) e `runCatching` (propagando `CancellationException`) così una fonte lenta o spenta non blocca mai le altre.
    6. **Le 4 fonti nell'ordine canonico `TODAY_SECTIONS` (`meteo`, `trasporti`, `calendario`, `scuola`):**
       - **`meteo`:** cerca in `catalog.rawSets` il set con `catalog.domain == "meteo"` e lo strumento `name == "adesso"` (o `name == "meteo_adesso"` — attenzione: controlla il prefisso effettivo in `RemoteToolSet.tools`!). Chiama con `{}` e accetta solo `SmartCard.WeatherNow` validata. `openPrompt = "Com'è il meteo oggi?"`.
       - **`trasporti`:** cerca in `catalog.rawSets` il set con `catalog.domain == "bus"` e lo strumento `prossimi_passaggi` (o `bus_prossimi_passaggi`). Chiama con `{"quanti": 3}` e accetta solo `SmartCard.BusDepartures` validata. `openPrompt = "Quando passa il prossimo autobus?"`.
       - **`calendario`:** SOLO se `"calendario" in sections` E `READ_CALENDAR` già concesso (`ContextCompat.checkSelfPermission == PERMISSION_GRANTED`) → legge `CalendarAccess.instances` da `now` a fine giornata locale (prossimi eventi), costruisce `SmartCard.CalendarDay` (solo se ci sono eventi oggi!). `openPrompt = "Che impegni ho oggi?"`.
       - **`scuola`:** SOLO se `"scuola" in sections`, cerca in `catalog.rawSets` il set con `catalog.domain == "cv"` e lo strumento `compiti` (o `cv_compiti`). Acquisisce `TurnPrivacy` tramite `researchForeground.get().captureTurn("che compiti ho per domani?", query = null, includeProfile = false)` e invoca lo strumento **dentro `withContext(turn)`** con `{"da": todayIso, "a": tomorrowIso}` (rispettando 100% `SourceBridgePolicy`, consensi, esclusioni `cv.agenda` e revoche!). Accetta solo `SmartCard.SchoolAgenda` validata. `openPrompt = "Che compiti ho per domani?"`.
    7. Inietta `TodayToolContext` (o `PampaiToolContext` in sola lettura con `actionsEnabled = false`, `confirm = { _, _, _ -> ToolOutput.error("sola lettura") }`) per eseguire gli strumenti remoti senza mai poter confermare o scrivere nulla!

#### 2.4 Prove richieste in Tappa 1 (tutte viste rosse prima della protezione, poi verdi)
1. **`SmartCardCatalogTest`:**
   - **Parità 100% con `ToolCard.supportedCapabilities.views`:** tutte le 25 viste dell'engine hanno un parser valido nel catalogo e una fixture realistica che passa `ToolCard.validated()` + `SmartCardCatalog.parse(...)`;
   - **Fail-closed:** versione != 1, campi mancanti, temperatura `minC > maxC`, `artworkUrl` su host estraneo (ripulita da `validated()`), `open` fuori prefisso, `durationMs` su foto, JSON corrotto → `null`;
   - **`ClockTimer.endsAtMillis`** calcolato correttamente da `createdAtMillis` / `updatedAtMillis` + `durationSeconds`;
   - **Selezione 1 sola scheda (`SmartCardSelector`):** più app insieme → esce **1 sola scheda**; priorità `WeatherAlert` > scrittura > lettura; `places/place` non duplica `AnswerSourceSet.place`; `locked = true` e `external = true` tornano sempre `null`; `openUri` mai fuori dal pacchetto verificato.
2. **`LocalToolCardsTest`:** verifica che `EventiCalendarioTool`, `EventoCreaTool`/`CalendarReceipts.verify`, `SvegliaCreaTool`, `SvegliaProssimaTool`, `TimerCreaTool`, `MusicaAdessoTool`, `MusicaCodaTool`, `PlaylistBraniTool` emettano `ToolCard` v1 valide che passano `SmartCardCatalog.parse`, preservando `ToolOutput.text` invariato.
3. **`TodayBriefingTest`:**
   - default (`meteo`, `trasporti`): chiama solo meteo e bus, MAI calendario né scuola;
   - accendendo `calendario` e `scuola`: legge anche calendario (solo con permesso) e scuola (passando da `TurnPrivacy` reale — senza consenso/con area esclusa non legge nulla!);
   - `locked = true` e `temporary = true`: zero chiamate agli strumenti e snapshot vuoto;
   - cache 5 minuti: seconda chiamata entro 5 minuti non reinvoca gli strumenti; dopo 5 minuti o cambio `todaySections` rilegge;
   - una fonte lenta/in errore non blocca le altre; nessuno strumento `isAction = true` può mai essere chiamato.

---

### Tappa 2 (`feature-assistant`) — Tutte le viste Fluid Engine delle schede intelligenti + `AnswerEvidence` + Golden

1. **Renderer delle schede (`feature-assistant/.../chat/cards/`):**
   - `SmartCardView.kt`: dispatcher su `SelectedSmartCard` (`compact: Boolean = false`) con intestazione app/icona (`AnswerSourceIcon`), corpo specifico per famiglia, e apertura verificata al tocco tramite `rememberAnswerSourceOpener()` (deep link `openUri` verificato → fallback `opener.receipt(receipt)` → messaggio in live region se fallisce).
   - `WeatherSmartCards.kt`: tutte le 8 viste `weather/*` (`now`, `day`, `week`, `hours`, `alert`, `window`, `trip`, `nowcast`) con `FluidEditorialCard`, `FluidStatChip`, `FluidLineChart` / `FluidBarChart` / `FluidMiniChart`, `fluidToneColors()`, `FluidTextStyles.numeric` / `largeNumeric`.
   - `SchoolSmartCards.kt`: tutte le 5 viste `school/*` (`grade`, `average`, `agenda`, `timetable`, `notice`).
   - `DeviceAndMediaSmartCards.kt`: `bus/departures` (con badge `lineColor` WCAG-checked), `calendar/event`, `calendar/day`, `clock/alarm`, `clock/timer`, `music/track`, `music/queue`, `music/playlist`, `file/converted`, `store/app`, `gallery/media`.
2. **Integrazione in `AnswerEvidence.kt` e `ToolResultCards.kt`:**
   - `AnswerEvidence` calcola `selectedCard = SmartCardSelector.select(receipts, shown, locked = locked, external = false)`.
   - Mostra `SmartCardView(selectedCard, compact = compact)` sopra le ricevute (sotto la cartolina mappa se coesistono domini distinti; zero doppioni se `places/place`).
   - Se `selectedCard != null && !selectedCard.receipt.isWrite`: nasconde la riga duplicata di quella sola ricevuta di lettura in `ToolResultCards` (le scritture restano SEMPRE visibili, e le altre app/ricevute restano righe di fonte!).
   - Rispetta `AnswerOrderTest` (nessuna regressione su ordine chat/pop-up).
3. **Prove UI + Golden (`SmartCardsUiTest.kt` + `SmartCardsGoldenTest.kt`):**
   - Copertura di tutte le 24 viste visibili (più `places/place` deduplicato), 1 sola scheda con più app, scheda malformata nascosta, `locked = true` nasconde la scheda, `compact = true` nel pop-up, scala testo 200%, TalkBack `contentDescription` / `CustomAccessibilityAction`, e cattura golden Roborazzi opzionale (quando `SCREENSHOT_DIR` è impostata) nei 4 casi (Liquid/Classic × Chiaro/Scuro) con dati estremi.

---

### Tappa 3 (`feature-assistant`) — Striscia «Oggi» nella pagina vuota + Impostazioni «Oggi»

1. **Collegamento in `ChatViewModel` + `ChatRoute` (`ChatEmptyPage` / `EmptyGreeting`):**
   - `ChatViewModel` espone `today: StateFlow<TodaySnapshot>` alimentato da `dagger.Lazy<TodayBriefing>` (così `DataStartupWiringTest` resta 100% verde!) e un metodo `refreshToday(locked: Boolean, temporary: Boolean)` chiamato all'apertura della pagina vuota (e al cambio di `todaySections` / `connectedDomains` / `locked` / `temporary`).
   - `TodayStrip.kt` (`feature-assistant/.../chat/TodayStrip.kt`): striscia orizzontale scorrevole (o impilata pulitamente a `fontScale >= 1.5f`) sotto la Perla in `ChatEmptyPage`, con le tessere compatte di `TodaySnapshot` (riusando gli stessi formattatori/icone delle schede `.7b`, `FluidEditorialCard` / `FluidGlassButton` / `FluidTextStyles.numeric`, `ContinuousCornerShape`). Al tocco chiama `onSuggestion(tile.openPrompt)`. Sparisce del tutto se `locked`, `temporary` o `tiles.isEmpty()`.
2. **Impostazioni → «Oggi» (`AssistantSettingsItems.kt`, `AssistantSettingsViewModel.kt`, `SettingsDirectory.kt`):**
   - Sezione/gruppo «Schermata iniziale · Oggi» (raggiungibile da ricerca Impostazioni con parole `"oggi schermata iniziale meteo trasporti calendario scuola"`) con 4 interruttori per `meteo`, `trasporti`, `calendario`, `scuola` legati a `PampaiSettingsStore.todaySections` e sottotitolo chiaro sul perché Calendario e Scuola sono spenti di serie (dati personali visibili all'apertura).
3. **Prove UI (`TodayStripTest.kt`):**
   - Default mostra solo meteo e trasporti (mai calendario/scuola finché spenti);
   - Accendendo calendario/scuola da Impostazioni compaiono e persistono;
   - `locked = true` e `temporary = true` nascondono la striscia e fanno zero letture;
   - Tocco su una tessera apre/invia la domanda pronta;
   - Layout pulito al 200% e su tablet; zero chiamate al modello (`AiOrchestrator`).

---

## 3. Verifica finale richiesta prima della chiusura

Per ogni tappa:
- Prove nuove viste **rosse** prima della protezione reale, poi **verdi**;
- `testDebugUnitTest --rerun` sui moduli toccati (e su tutti e 3 i moduli alla fine della tappa 3);
- `:app:lintDebug :core-assistant:lintDebug :feature-assistant:lintDebug` (0 errori, 0 avvisi nuovi nei file toccati);
- Alla chiusura della tappa 3: `:app:assembleDebug :app:verificaMetodiDexDebug :app:assembleProva :app:verificaMetodiDexProva` (`lintVitalProva` verde), `DataStartupWiringTest` verde, `git diff --check` pulito, `engine/` e `core-assistant/schemas/` invariati (0 file), albero pulito, nessun push;
- Rapporto aggiornato in `docs/piano-4.0/F7b-report.md`.
