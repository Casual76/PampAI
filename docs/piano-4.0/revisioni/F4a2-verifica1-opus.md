# F12.pampai.4a2 · Verifica giro 1 (K1–K11) · Critico indipendente 2 (Claude Opus 5.5, `high`)

- **Ramo:** `f12/4a2-consenso-dalle-app`, HEAD `5730567` (solo report), ultimo commit di codice `32b6253`.
- **Delta revisionato:** `2ea39fc..32b6253` (27 file: 19 di produzione, 8 di prova), più il commit di sole prove rosse
  `42f440b`. `32b6253..5730567` tocca solo `docs/piano-4.0/F4a2-report.md`.
- **Metodo:** revisione del codice vero, file per file, senza fidarmi del report. Letti: brief delle correzioni, la mia
  critica precedente (`F4a2-critica-opus.md`), sezione 8 del report e tutti i file del delta. In più, letture mirate di
  ciò che il delta tocca di riflesso: `ResearchRunner.validatePlan`, `MemoryRepository.observeVaultProblem/observeBlockedApps`,
  `AiAssistHost.setAppConsent/setBlocked/forget` e `AiAssistModel.pageAddress` nell'engine.
  Niente Gradle, nessuna modifica ai sorgenti, nessun altro file `F4a2-verifica1-*` letto.

## Verdetto: **SI UNISCE**

Gli undici punti sono chiusi nel codice, non solo nel report. Le due regressioni gravi del giro precedente sono risolte
alla radice, nel registro e non nella UI:
- il tetto di Consumi non è più la «finestra globale» della ricerca (K1);
- il ripiego finto da 128k token non c'è più (K2).

Non trovo regressioni. Restano quattro rilievi bassi o cosmetici (sotto), nessuno dei quali blocca l'unione.

## Tabella K1–K11

| ID | Esito | Dove l'ho verificato |
|---|---|---|
| **K1** | **Chiuso** | `BudgetLedger.kt:6-7` (`USER_DAILY_CAP_ID`), `:60-66`: `researchGlobals` e `activeResearchGlobals` escludono l'id, e `uncappedByProfile` dipende solo dai limiti del Profilo. Profilo futuro o scaduto + AI-06 → `NO_GLOBAL_WINDOW`; il background senza `profile-global` → `NO_GLOBAL_WINDOW`. `DurableFoundation.kt:32` esclude l'id da «finestra globale presente»; `:35-39` vale come tetto in più, senza `UNKNOWN_PRIOR_TOKENS` sui tetti a token illimitati. `ResearchScheduler.kt:50-51` filtra l'id dalla politica. `futureBudgetEligibility` usa ancora i bordi del tetto giornaliero (`:231`), quindi a tetto esaurito riprova a mezzanotte. `:170` `prepareForReserve` rinnova la finestra prima del controllo. `UpdatesRoute.kt:44,82-86,181` e `ProfileViewModel.kt:99-103,221`: elenco filtrato, `existing` scelto per id esplicito (`profile-global`/`profile-background`), salvataggio con l'id del tetto giornaliero rifiutato. `rememberSaveable` ora usa anche `existing?.id` come chiave. Prova UI vera (`UpdatesIsolationTest`) con `spend-cap-daily` più recente di `profile-global`. |
| **K2** | **Chiuso** | `FOREGROUND_REQUEST_CAP_BOUNDS`/`foregroundFallbackBounds` spariti (grep vuoto); `RuntimeBudgetCoordinator.kt:158-167` passa `valid?.…` senza rifiutare prima del registro. `BudgetLedger.kt:82-100`: con soli tetti a richieste l'ammissione non chiede limiti di token (anche `maxOutputTokens == null`), controlla `used+1 > requests` con `addExact` e scrive `UNCAPPED_UNKNOWN`, 0/null. Con almeno un tetto a token o a spesa resta la vecchia guardia fail-closed (`:101-133`). `settle` (`:148`) tiene `UNCAPPED_UNKNOWN` senza `usage`, quindi un tetto a token futuro risponde `UNKNOWN_PRIOR_TOKENS`. Ci sono prove per i tre casi del brief. |
| **K3** | **Chiuso** | `SpendCapCoordinator.kt`: `zoneProvider` (`:62`); `syncLock` unico per `setDailyRequestCap`, `syncFromSettings` e `refreshIfDayChanged` (`:91,133,195`). Prima il registro (`:99`), poi DataStore (`:101`); su errore di DataStore il registro torna al valore precedente in `NonCancellable` e l'errore si rilancia, `CancellationException` compresa (`:102-125`). Su errore di Room memoria e DataStore restano com'erano. Il rinnovo rilegge `activeLimit` dentro il lucchetto e scatta su `now >= end`, `now < start` o cambio di fuso (`:204-208`). `observeStatus()` combina `dayTick` e `dayRolloverFlow` (`:143-161`); `UsageViewModel.kt:127-162` ricalcola «oggi» e il periodo a mezzanotte e al `dayTicks`. `setDailyCap` (`:185-196`) rilancia la cancellazione ed espone l'errore. La prova di concorrenza usa barriere vere su `configure`/`removeCap`. |
| **K4** | **Chiuso** | `AssistHistoryStore.kt:118-169`: `record` cattura `seenGen` e accoda senza bloccare. La guardia (`revoking` → `seenGen < minAcceptedGen` → `awaitingReauth`) gira **dentro** la lambda eseguita dal consumatore FIFO, sullo stesso filo seriale di `deleteApp` (`:185-188`). `beginForget`/`endForget` incrementano la generazione (`:104-116`). Nessun orologio civile. `awaitingReauth.remove(app, gate)` al primo sì e ricontrollo dopo la lettura del consenso (`:161-166`). Le righe di diagnostica non contengono testo dell'utente. Ho ripercorso le sequenze callback sospeso / `deleteApp` / `endForget` / fine concorrente / riautorizzazione: nessuna riapparizione e nessuna perdita dopo il nuovo sì (salvo il caso limite R2). |
| **K5** | **Chiuso** | `UsageRoute.kt` `parseDailyCapInput`: vuoto, non cifre, negativo, overflow e fuori `1..100_000` → `Error`; `"0"` → `Remove`. `FluidPromptValidation` blocca la conferma e `onConfirm` ignora `Error`, quindi `setDailyCap` non viene chiamato e il tetto resta. |
| **K6** | **Chiuso** | `AssistRevocationCoordinator.kt:151-154`: `scope.async` (`SupervisorJob + IO`) + `NonCancellable`; il chiamante annullato non tronca la revoca. `forgetApp` (`:71-118`) esegue ogni passo in un `try` separato e alla fine lancia `RevocationPartialException` (passo e tipo, senza testo). Stesso schema in `clearAppHistory`. I tre ViewModel catturano tutto tranne `CancellationException` ed espongono `actionError`, mostrato con `FluidInlineMessage(tone = FluidTone.Danger, onDismiss)`. Nota: il brief scrive `FluidTone.Error`, il prompt di verifica `Danger`; nel codice c'è `Danger`, coerente con il resto della pagina. |
| **K7** | **Chiuso** | `AssistAppsViewModel.kt:161-170`: con `false` chiama `host.setAppConsent(pkg, NotAsked)`. Nell'engine `setAppConsent` con `NotAsked` non ferma nulla e non concede (`AiAssistHost.kt:241-249`). Il sottotitolo dice «riporta l'app a «Da chiedere»». C'è la prova Background → `consent_required`. |
| **K8** | **Chiuso** | Il costruttore `@Inject` passa `revokeGrant = researchSources.revoke(id)`; niente seconda `forgetFromGrant`. La prova usa il costruttore di produzione con un `ResearchSources` vero, una `spyk` sulla memoria e la cache delle ricevute. |
| **K9** | **Chiuso** | `OnSharedPreferenceChangeListener` registrato su `PampaiAssistHosting.CONSENTS` e tolto in `onCleared` (`:83-97`); `refresh()` al `ON_RESUME` (`AssistAppsRoute.kt`, `DisposableEffect` + `LifecycleEventObserver`). `observeVaultProblem()` → `memoryAvailable = false`, interruttore disabilitato con «Memoria temporaneamente non disponibile». `observeAppCounts()` = `SELECT app, COUNT(*), MAX(appName) … GROUP BY app`: solo una query, senza entità nuove, quindi lo schema non cambia. La prova sul ViewModel vero controlla anche `observeAllCalls == 0`. |
| **K10** | **Chiuso** | `MainActivity.entryOf`: tutta l'estrazione sta in `runCatching`; in caso d'errore `replaceExtras(null)` (protetto) e `null`. `EntryHolderViewModel` (`by viewModels()`) conserva la richiesta pendente; `PampaiRoot.markConsumed` → `onEntryConsumed(stamp)` la azzera. `EntryRequest.stamp` ora è monotono e unico (`nextEntryStamp`). Ho controllato la rotazione prima e dopo il consumo, e la caduta durante l'onboarding (`onDropped`). |
| **K11** | **Chiuso** | `SafePageAddress.validate` lavora tutto su `android.net.Uri`: gerarchico e assoluto, schema consentito, `userInfo == null`, nessuna `@` nell'authority, host con regex stretta (rifiuta `not_a_host`), porta verificata sull'authority grezza in `1..65535`, controlli `\p{Cc}\p{Cf}` sia sul testo grezzo sia su authority, path, query e fragment decodificati. Entrambi gli `intentFor` aggiungono `CATEGORY_BROWSABLE` + `setPackage` + `NEW_TASK`. Voci `untrusted` senza «Apri in». `http` escluso, come in `AiAssistModel.pageAddress` dell'engine (`NonPageSchemes`). `FluidStatusBadge` per «In sottofondo». Via i chip doppi (le azioni restano nella barra, compreso «Svuota tutto») e il `FluidSectionHeader` doppio. Etichetta «PampAI»; nota sui tentativi e testi «tentativi» in Consumi. |

## Rilievi residui (nessuno bloccante)

### R1 · **Basso** — `ResearchRunner.validatePlan` conta ancora il tetto giornaliero come finestra globale
- **File:** `core-assistant/.../research/ResearchRunner.kt:289-291` (`caps.any { !it.backgroundOnly }`, senza filtro su
  `USER_DAILY_CAP_ID`). È l'unico punto che legge i tetti e non è stato isolato.
- **Scenario:** limite del Profilo scaduto, «Limiti degli aggiornamenti» attivo e AI-06 acceso. Un lavoro di sottofondo
  con sintesi già completa (`completedSynthesis`, senza invii) supera `validatePlan` e viene finalizzato; prima del ramo si
  fermava con `BACKGROUND_LIMITS_REQUIRED`.
- **Impatto:** nessuna chiamata in rete. `reserve` (`NO_GLOBAL_WINDOW`) e `backgroundBudgetReason` (`NO_BUDGET_WINDOW`)
  escludono già il tetto giornaliero, quindi nessun invio viene sbloccato. È solo un'incoerenza di difesa in profondità.
  Correzione di una riga: `it.id != USER_DAILY_CAP_ID` nel filtro.

### R2 · **Basso** — Se `host()` fallisce in `forgetApp`, la cronologia di quell'app resta muta fino al prossimo «Dimentica»
- **File:** `AssistRevocationCoordinator.kt:73-91`.
- **Scenario:** `host()` lancia (ospite non costruibile). `endForget` riceve `isAllowed = { null?.… == Allowed }`, che è
  sempre falso. La guardia `awaitingReauth` non si toglie mai, quindi per tutta la vita del processo ogni voce nuova di
  quell'app viene scartata, con una riga in diagnostica, anche dopo un nuovo sì.
- **Correzione:** nella lambda rileggere `runCatching { host().consents.appConsent(pkg) }` invece di catturare
  `assistHost`. Caso raro: con un ospite che non si costruisce, l'assistenza è già ferma.

### R3 · **Nit** — Cassaforte non ancora aperta: «Può proporre ricordi» acceso per un attimo anche su app bloccate
- **File:** `AssistAppsViewModel.kt:110-113,142`; `MemoryRepository.kt:107,152`.
- Con lo stato `NotOpened`, `observeBlockedApps()` emette un insieme vuoto e `observeVaultProblem()` emette `null`, quindi
  `memoryProposalAllowed = true` finché `ensureOpen()` (lanciato in `init`) non finisce. Dura un attimo, e un tocco in quel
  momento scrive solo il blocco: nessun danno. K9 chiedeva solo `Unreadable`, che è coperto.

### R4 · **Nit** — Annullamento dopo la scrittura di DataStore in `setDailyRequestCap`
- **File:** `SpendCapCoordinator.kt:100-125`.
- Se la `CancellationException` arriva dopo che DataStore ha già scritto ma prima che `setSpendCapDailyRequests` ritorni,
  il ripristino riporta il registro al vecchio valore mentre DataStore tiene il nuovo. Il disallineamento dura fino al
  prossimo `SpendCapStartupStep` (`once = false`). La finestra è di pochi microsecondi; lo segnalo solo per completezza.
- Collegato: `appGen` e `minAcceptedGen` di `AssistHistoryStore` tengono una voce per ogni app dimenticata per tutta la
  vita del processo (`awaitingReauth` invece si svuota). Sono poche voci e va bene così.

## Schemi Room ed engine (verificati qui, con git)

| Controllo | Esito |
|---|---|
| `7.json`, `8.json`, `9.json` vs `1a7ea23` | **byte-identici** (`git diff --quiet` sui blob) |
| `10.json` vs `5bb95dd` | **intatto** |
| `git diff 2ea39fc..HEAD -- core-assistant/schemas` | vuoto |
| `git diff 1a7ea23..HEAD -- engine engine.properties` | **vuoto** |
| sottomodulo `engine` | `31ca700a22961fd754039b8b94b7e4f98695a6f6`, pulito |
| nuova query `observeAppCounts` | solo `@Query` su una tabella esistente, `AssistAppHistoryCount` è un POJO: nessun cambio di schema |
| `32b6253..5730567` | solo `docs/piano-4.0/F4a2-report.md` |

I 1015 test XML e la build R8 (`:app:assembleProva`) sono sulla VM Linux e non li ho visti di persona. Le prove nuove che
ho letto sono vere e non tautologiche:
- barriere su `configure`/`removeCap` per la corsa di mezzanotte;
- server HTTP finto con contatore di chiamate (`UNBOUNDED_INPUT` con 0 chiamate, `CAP_EXCEEDED` a 2/2);
- `ResearchSources.revoke` vero con `spyk`;
- `AssistAppsViewModel` vero con `SharedPreferences` e flusso della cassaforte;
- `UpdatesRoute` vera in Compose;
- `Intent` avvelenato con `BadParcelableException`.

Unica prova debole: `clockBackAfterForgetAllowsReauthorizedEntry` passa per costruzione, perché la guardia non usa più
l'orologio. Resta utile come protezione contro una regressione futura.

## Conclusione

**SI UNISCE.** I rilievi R1 e R2 valgono una riga ciascuno e possono andare nel prossimo giro (`.4b`) o in un piccolo
commit prima dell'unione, a scelta di Alessio. R3 e R4 non richiedono interventi.
