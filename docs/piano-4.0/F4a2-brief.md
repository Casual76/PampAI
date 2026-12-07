# Brief · F12.pampai.4a2 — «Consenso, "Dalle app" e consumi per app»

- **Ramo:** `f12/4a2-consenso-dalle-app` (da `main` con `.1a`, `.1b`, `.3`, `.4a1` già uniti e **Fluid Engine R34 `31ca700`**)
- **Ambiente di esecuzione:** **VM Cloud Linux** (`computeinstance-e07ygww4cvs71pb2ht`, `gradle-slots` Linux a 5 posti) — vedi sezione finale per avvio worktree, `gradle-slots` e `git push` del ramo di lavoro.
- **Base vincolante:** leggi prima [brief-comune.md](brief-comune.md) e la sezione `F12.pampai.4a2` di [piano.md](piano.md).
- **Schema Room:** passa da **v9 a v10** (colonna `callerApp: String? = null` + indice in `usage_events`, `@AutoMigration(9, 10)`, `10.json` esportato; **`7.json`, `8.json`, `9.json` byte-identici!**).
- **Proprietario esclusivo:** `feature-assistant/.../assist/` (nuovo package UI: «App che usano PampAI» e «Dalle app»), `PampaiRoot.kt` + `AriaDrawer.kt` (rotte e voci nuove), `core-assistant/.../assist/AssistRevocationCoordinator.kt` + `AssistSpendMonitor.kt` (nuovi), `AssistHistoryStore.kt` (`observeAll`), `AssistUsage.kt`, `UsageRepository.kt`, `UsageViewModel.kt`, `UsageRoute.kt`, `PampaiDatabase.kt` (v9 → v10), `MainActivity.kt` (`EXTRA_ASSIST_CHAT`/`EXTRA_ASSIST_APP`).
- **Vincoli assoluti:** **NON modificare `engine/` né `engine.properties`**, **NON leggere né stampare chiavi/segreti** (usa solo stringhe finte innocue), **nomi di metodi di test brevi (< 50 caratteri)** (anche per compatibilità Windows in locale!).

---

## 1. Obiettivo

Dare all'utente il controllo completo, trasparente e revocabile sulle app Pampa che usano PampAI:
1. pagina **«App che usano PampAI»** (consensi granulari, blocco, revoche, memoria per app);
2. prima versione di **«Dalle app»** costruita già coi componenti **Fluid Engine 4.0** (voci di `assist_history` raggruppate per app, «Apri in `<app>`», badge «In sottofondo», cancellazione per voce/app/tutto, diagnostica errori di scrittura);
3. **tabella delle revoche** completa e testata riga per riga;
4. **consumi per app** in `usage_events` (Room v10) e in `UsageRoute`, più **avviso all'80% e blocco effettivo al 100%** del tetto di spesa (`AI-06` di Mail);
5. **domande in sottofondo** (`AiAssistOrigin.Background`, P-16) verificate end-to-end.

---

## 2. Parti da realizzare (requisiti completi)

### A. Schema Room v9 → v10 e consumi per app (`usage_events`)
1. In `PampaiDatabase.kt`:
   - `PAMPAI_DB_VERSION = 10`.
   - In `UsageEventEntity`: aggiungi `val callerApp: String? = null` e `Index("callerApp")`.
   - Aggiungi `AutoMigration(from = 9, to = 10)` ed esporta `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/10.json`.
   - **`7.json`, `8.json`, `9.json` devono restare byte-identici!**
   - Aggiorna `MigrationsTest` (versione corrente 10) e aggiungi `Migration9To10Test` con `MigrationTestHelper` su `9.json` reale (righe `usage_events` preesistenti → `callerApp == null` dopo migrazione + inserimento/lettura righe con `callerApp` popolato + `assist_history` preservata).
2. In `UsageEvent`, `UsageRepository`, `AssistUsage` e `AssistExecutor`:
   - Aggiungi `val callerApp: String? = null` a `UsageEvent` e mappalo da/verso `UsageEventEntity`.
   - In `AssistUsage.sink(callerApp: String, record: Boolean)` e `AssistExecutor`: salva `callerApp = call.caller.packageName` (solo il pacchetto, **mai** testo della domanda/risposta/pagina; con `history = none` continua a non scrivere in `usage_events`!).

### B. Pagina «App che usano PampAI» (`feature-assistant/.../assist/`)
1. **Accesso:** nuova rotta `Routes.AssistApps` in `PampaiRoot.kt`, raggiungibile da Impostazioni (sezione dedicata o riga chiara «App che usano PampAI») e tramite azione dalla top-bar / intestazione di «Dalle app».
2. **Componenti 4.0:** usa `FluidScreen`, `FluidSectionHeader`, `FluidListGroup`, `FluidListRow`, `FluidToggle`, `FluidButton`, `FluidAlert`, `FluidInlineMessage` (mai Material3 raw, nessuna `motif` deprecata).
3. **Elenco app:** unisce le app note di `AiAssistPolicy.DEFAULT` (e varianti `.debug` se `variant.testBuild`) con eventuali app presenti in `host.consents` o `assist_history` o `memoryRepository.observeBlockedApps()`. Nome e icona risolti da Android `PackageManager` (su `Dispatchers.IO`, con cache in memoria e fallback sicuro al nome della policy / `entry.appName` se non installata!).
4. **I 4 controlli distinti per ogni app (tutti passano da `AiAssistHost` / `MemoryRepository`):**
   - **«Può chiedere»** (`host.setAppConsent(pkg, Allowed / Ask)` — e controllo esplicito **«Blocca app»** `host.setBlocked(pkg, true / false)`, che ferma subito eventuali domande in corso);
   - **«Può mandare la pagina»** (`host.setPageConsent(pkg, Allowed / Ask / Denied)` — mostrato solo se `policy.allows(pkg, ScopePage)`, ferma subito domande in corso con pagina se revocato);
   - **«Può mandare i file»** (`host.setFileConsent(pkg, Allowed / Ask / Denied)` — mostrato solo se `policy.allows(pkg, ScopeFile)`, con sottotitolo chiaro che l'invio file sarà attivo con supporto file se `host.files == null`);
   - **«Può proporre ricordi»** (`memoryRepository.setAppBlocked(pkg, !allowed)` letto da `observeBlockedApps()`): **esplicitamente distinto** dall'uso di ricordi personali nelle risposte alle app (D9 / PA-21: le app non leggono mai i ricordi personali della persona, possono solo proporne di nuovi!).
5. **Azioni per app (con conferma `FluidAlert`):**
   - «Togli la cronologia» → `revocations.clearAppHistory(pkg)`
   - «Togli i ricordi di quest'app» → `revocations.forgetAppMemories(pkg)`
   - «Dimentica l'app» → `revocations.forgetApp(pkg)`

### C. Pagina «Dalle app» — prima versione (`feature-assistant/.../assist/`)
1. **Accesso:** nuova rotta `Routes.FromApps` in `PampaiRoot.kt`, voce **«Dalle app»** nel cassetto `AriaDrawer` (e supporto di `MainActivity.entryOf(intent)` per `AssistGateActivity.EXTRA_ASSIST_CHAT` / `EXTRA_ASSIST_APP` che porta a `Routes.FromApps`, pronto per `.4b`!).
2. **Componenti 4.0:** costruita già con `FluidScreen`, `FluidListGroup`, `FluidListRow`, `FluidCard`, `FluidChip`, `FluidInlineMessage`, `FluidAlert` (non aspetta `.6`!).
3. **Dati live e diagnostica:**
   - Aggiungi `fun observeAll(): Flow<List<AiAssistHistoryEntry>>` ad `AssistHistoryStore` (sopra `AssistHistoryDao.observeAll()`).
   - Se `AssistHistoryStore.diagnostics` contiene errori di scrittura recenti, mostra un `FluidInlineMessage(..., tone = FluidTone.Warning)` (solo codice/conteggio, **mai** testo utente) così l'errore di scrittura è visibile nella UI/diagnostica (`piano.md:427`).
4. **Raggruppamento per app (PA-15):**
   - Voci raggruppate per `entry.app` (nome e icona letti da Android su IO con fallback a `entry.appName`, ordinate per attività più recente, con conteggio voci); **nessuna cancellazione automatica** delle voci.
   - Supporta fluidamente **200+ voci su 3+ app** (`LazyColumn` / `FluidScreen` con `key` stabili per gruppo e voce, nessun caricamento sincrono di icone sul thread UI).
5. **Dettaglio di ogni voce:**
   - Mostra domanda (`question`), risposta (`answer`), eventuale `pageTitle`, ricevute (`receipts`), esito (`outcome`), data/ora.
   - **Sicurezza (Promessa 6 `untrustedContract`):** mostra `question` e `answer` come **testo semplice**, senza mai caricare link, anteprime o immagini remote!
   - **Domande in sottofondo (P-16):** le voci con `entry.origin == AiAssistOrigin.Background` mostrano chiaramente il badge/etichetta **«In sottofondo»**.
   - **«Apri in `<app>`» (P-14):** quando `entry.pageAddress` è presente e valido (valida lo schema: solo `http`/`https` oppure URI non-`file:`/`non-javascript:`/`non-content:` diretto esplicitamente a `setPackage(entry.app)`!), mostra l'azione «Apri in `<appName>`» che avvia l'Intent in `runCatching` (con feedback gentile se l'app non può aprirlo, mai crash!).
   - **Eliminazione:** singola voce (`delete(requestId)`), tutte le voci di un'app (`deleteApp(app)`), o tutte le voci (`clear()`, con conferma `FluidAlert`).

### D. Tabella delle revoche (`core-assistant/.../assist/AssistRevocationCoordinator.kt`)
Implementa un coordinatore `@Singleton` iniettato in `core-assistant` con i 4 metodi espliciti e **una prova di unità dedicata per ogni riga**:
1. **`forgetApp(packageName: String)` — «Dimentica l'app»:**
   - Chiama `host.forget(packageName)` (cancella i consensi e **ferma subito** tutte le domande in corso dell'app!).
   - Chiama `historyStore.deleteApp(packageName)` (dopo `host.forget`, sfruttando la coda serializzata di `AssistHistoryStore` — e attendi/garantisci che l'eventuale `record` della domanda appena interrotta da `host.forget` non faccia riapparire una voce dopo la cancellazione! **Attenzione al rilievo #5 di Sol in `.4a1`:** `host.forget` ferma la sessione → `finish()` può accodare `history.record(...)` subito dopo → esegui `historyStore.deleteApp(packageName)` dopo un giro o segna/filtra la revoca di `packageName` con una guardia temporale/generazionale in `AssistHistoryStore` o in `forgetApp` così la voce della sessione appena uccisa da `forget` NON riappare MAI!).
   - Invoca un hook opzionale `onForgetChats: suspend (String) -> Unit = {}` (predisposto per `.4b`/`.4c`: chat dei file, chat di testo e copie dei file).
   - Cancella i ricordi proposti dall'app (`memoryRepository.forgetFromApp(packageName)`) e resetta lo stato bloccato memoria (`memoryRepository.setAppBlocked(packageName, false)`).
   - **NON tocca** le chat normali di PampAI dell'utente (nemmeno quelle che contengono risultati di tool di quell'app!).
2. **`clearAppHistory(packageName: String)` — «Togli la cronologia»:**
   - Cancella le voci di `assist_history` dell'app (`historyStore.deleteApp(packageName)`) + hook `onForgetChats(packageName)` (chat e copie dei file subito).
   - **NON tocca** consensi Assist, domande in corso, ricordi proposti, né chat normali di PampAI.
3. **`forgetAppMemories(packageName: String)` — «Togli i ricordi di quest'app»:**
   - Chiama `memoryRepository.forgetFromApp(packageName)`.
   - **NON tocca** consensi Assist, cronologia «Dalle app», né chat normali di PampAI.
4. **`revokeSourceGrant(grantId: String)` — «Revoca la fonte»:**
   - Revoca il grant in `SourceGrantDao` (verifica il metodo esatto esistente in `core-assistant/.../db/` e `MemoryRepository`!) e rimuove i ricordi legati a quel grant (`memoryRepository.forgetFromGrant(grantId)`).
   - **NON tocca** consensi Assist né cronologia «Dalle app».
5. **Distinzione D9:** verifica esplicitamente che accendere «Può proporre ricordi» (`setAppBlocked(pkg, false)`) lascia i ricordi personali dell'utente completamente esclusi dal prompt di `AssistExecutor` (PA-21).

### E. Consumi per app + avviso all'80% e blocco al 100% del tetto (`AI-06`)
1. **Sezione «Per app» in `UsageViewModel` e `UsageRoute`:**
   - Raggruppa gli `UsageEvent` del periodo selezionato per `callerApp` (mostrando sia «PampAI (chat)» per `callerApp == null` sia ciascuna app esterna con nome leggibile, numero richieste, token e costo stimato).
2. **Tetto di spesa + avviso 80% + blocco 100% (`core-assistant/.../usage/SpendCapCoordinator.kt` + `UsageRoute`):**
   - Aggiungi in `PampaiSettingsStore` il tetto mensile/giornaliero opzionale (es. `spendCapDailyRequests: Int?` e/o `spendCapMonthlyUsd: Double?`, di serie `null` = nessun tetto utente extra finché non configurato, oppure sincronizzato su `BudgetLedger.configure(BudgetCap(...))`!).
   - Quando un tetto è configurato:
     - Scrivi/aggiorna la finestra globale reale in `BudgetLedger` (`BudgetCap`), così **`RuntimeBudgetCoordinator` applica il blocco duro al 100% PRIMA del trasporto** sia per la chat di PampAI sia per **tutte** le domande delle app esterne (`CAP_EXCEEDED` / `MONEY_CAP_EXCEEDED` → `AiAssistError.LimitReached`, zero chiamate al fornitore!).
     - Esponi `SpendCapStatus` (`None`, `Ok(used, cap, percent)`, `Warning80(used, cap, percent)` per `percent >= 80 && percent < 100`, `Blocked100(used, cap)` per `percent >= 100`) calcolato dai consumi/tentativi reali nella finestra attiva.
     - In `UsageRoute`: mostra il controllo per impostare/togliere il tetto (es. chip rapidi o dialogo pulito `FluidAlert`) + barra/riepilogo stato + **`FluidInlineMessage` Warning all'80%** + **`FluidInlineMessage` Error al 100%** (con opzione per alzare/togliere il tetto).

### F. Domande in sottofondo (`AiAssistOrigin.Background`, P-16)
- Verifica che in `PampaiAssistHosting` / `AssistExecutor` / `AssistHistoryStore`:
  - una domanda `origin = AiAssistOrigin.Background` da un'app con consenso `Allowed` passi dallo stesso `RuntimeBudgetCoordinator` (compreso il blocco al 100% del tetto) e dagli stessi `AiAssistLimits`, salvi `origin = AiAssistOrigin.Background` in `assist_history` e `callerApp` in `usage_events`, e compaia in «Dalle app» marcata «In sottofondo»;
  - una domanda `origin = AiAssistOrigin.Background` da un'app senza consenso (`Ask` o `Denied`) venga rifiutata subito (`consent_required` / `not_authorized`) con zero chiamate all'esecutore e senza aprire finestre!

---

## 3. Prove obbligatorie (rosse prima → verdi dopo)

Usa nomi di metodi di test **brevi (< 50 caratteri)**!
1. **Test rossi prima** (committati separatamente dopo verifica rossa):
   - **Migrazione Room `9 → 10` (`Migration9To10Test`):** da `9.json` reale con righe `usage_events` e `assist_history` → `callerApp == null` sulle righe vecchie, inserimento/lettura nuove righe con `callerApp`, `7.json`/`8.json`/`9.json` byte-identici, `10.json` esportato.
   - **Tabella delle revoche (`AssistRevocationTest` — UNA PROVA PER RIGA + D9):**
     - `forgetAppRevokesAllAndKeepsChats` (consensi revocati, domanda in corso fermata, cronologia `assist_history` vuota **senza riapparizione della sessione appena uccisa!**, hook chat/file chiamato, ricordi proposti dell'app rimossi, chat normali di PampAI intatte!);
     - `clearHistoryKeepsConsentsAndMemories`;
     - `forgetMemoriesKeepsConsentsAndHistory`;
     - `revokeSourceKeepsAssistAndHistory`;
     - `memoryProposalAllowanceNeverExposesPersonalMemory` (D9 / PA-21).
   - **Consumi per app + 80% / 100% (`SpendCapTest` + `UsagePerAppTest`):**
     - `assistWritesCallerAppToUsageEvents` (e `history = none` continua a non scrivere in `usage_events`);
     - `usageGroupsByCallerApp`;
     - `capWarnsAt80Percent` (`Warning80` visibile anche nella UI `UsageRoute`);
     - `capBlocksAt100PercentBeforeNetwork` (al 100% **zero** chiamate HTTP sia da chat sia da app esterna, `AiAssistError.LimitReached` all'app, `Blocked100` in UI).
   - **Domande in sottofondo (`AssistBackgroundOriginTest`):**
     - `backgroundNeedsExistingConsent` (rifiutata se `Ask`/`Denied`, zero chiamate);
     - `backgroundAllowedRespectsCapAndMarksOrigin` (salvata con `origin = background`, marcata «In sottofondo» in UI, fermata al 100% del tetto).
   - **UI «Dalle app» e «App che usano PampAI» (Compose Robolectric in `:feature-assistant`):**
     - `fromAppsGroups200EntriesAcross3Apps` (200 voci su 3 app, raggruppate per app, badge «In sottofondo», «Apri in `<app>`» solo con `pageAddress` valido/sicuro, testo semplice senza caricamento link/immagini, cancellazione singola/app/tutto, banner diagnostica su errore scrittura);
     - `assistAppsTogglesPassThroughHostAndMemory` (i 4 permessi, blocco, conferma su «Dimentica l'app»).
   - **Deep-link `MainActivity` (`MainEntryTest`):** `EXTRA_ASSIST_CHAT`/`EXTRA_ASSIST_APP` letti e rimossi in sicurezza, apertura `Routes.FromApps`.

---

## 4. Istruzioni operative VM Cloud Linux (`computeinstance-e07ygww4cvs71pb2ht`)

1. **Setup worktree Linux (prima cosa da fare):**
   - Controlla `git rev-parse HEAD` e assicurati di partire da `origin/main` aggiornato (`git fetch origin` e crea/sposta il ramo `f12/4a2-consenso-dalle-app` su `origin/main`).
   - Verifica il sottomodulo `engine/`: se vuoto esegui `git submodule update --init --recursive` e conferma `git -C engine rev-parse HEAD` == `31ca700a22961fd754039b8b94b7e4f98695a6f6`.
   - Assicurati che `local.properties` abbia `sdk.dir=/opt/android-sdk` (senza leggere/stampare eventuali segreti) e che `gradlew` sia eseguibile in LF (`chmod +x gradlew`, e se ha CRLF usa `tr -d '\r' < gradlew > gradlew.lf && chmod +x gradlew.lf` o `bash` come negli altri progetti VM).
2. **Build Gradle SEMPRE via `gradle-slots` MCP della VM!**
   - Prima di OGNI build chiama `gradle_prepare` (MCP `gradle-slots` locale sulla VM!) e lancia il comando esatto restituito dal runner.
   - Metti `--rerun` dopo **OGNI singolo task di test**:
     ```bash
     :core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:processReleaseManifest --max-workers=2
     ```
   - Verifica se `:app:assembleProva` (R8) è buildabile sulla VM (se manca `pampa.jks` sulla VM, lancia almeno `:app:compileProvaKotlin` e segnalalo chiaramente nel report così firmiamo gli APK in locale!).
3. **Verifiche artefatti finali e consegna:**
   - Leggi TUTTI i `TEST-*.xml` nei 3 moduli: 0 fallite, 0 errori, 0 saltate, 0 stale rispetto all'ultimo commit di codice.
   - Verifica `7.json`, `8.json`, `9.json` byte-identici (`git diff origin/main..HEAD` vuoto su tutti e tre) e `10.json` esportato e valido.
   - Verifica `git diff -- engine engine.properties` vuoto e sottomodulo pulito a `31ca700`.
   - Scrivi il rapporto finale in `docs/piano-4.0/F4a2-report.md` (tabella requisiti, tabella revoche, conteggi XML per modulo, stato APK/R8, lista commit).
   - Committa tutto sul ramo `f12/4a2-consenso-dalle-app` e fai **`git push -u origin f12/4a2-consenso-dalle-app`** (approvato esplicitamente da Alessio per sincronizzare la VM col PC locale!). **NON toccare né fare push su `main`!**
