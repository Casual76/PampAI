# Brief Correzioni · F12.pampai.4a2 (Giro 1 · K1–K11)

- **Ramo:** `f12/4a2-consenso-dalle-app` (base `5bb95dd`, con le due critiche indipendenti già committate)
- **Ambiente di esecuzione:** **VM Cloud Linux** (`computeinstance-e07ygww4cvs71pb2ht`, `gradle-slots` Linux)
- **Fonti dei rilievi (leggile entrambe per intero prima di toccare codice):**
  1. [F4a2-critica-sol.md](revisioni/F4a2-critica-sol.md) — Critico 1 (Sol `xhigh`, 12 rilievi)
  2. [F4a2-critica-opus.md](revisioni/F4a2-critica-opus.md) — Critico 2 (Opus 5.5 `high`, 14 rilievi)
- **Vincoli assoluti:**
  - Prima cosa sulla VM: `git fetch origin && git checkout f12/4a2-consenso-dalle-app && git reset --hard origin/f12/4a2-consenso-dalle-app` (assicurati di avere questo brief e le due critiche!).
  - **NON modificare `engine/` né `engine.properties`** (`git diff -- engine engine.properties` vuoto, sottomodulo `31ca700`).
  - **Schema Room resta v10** (`7.json`, `8.json`, `9.json`, `10.json` invariati).
  - Nomi dei metodi di test **brevi (< 50 caratteri)**!
  - Prima scrivi e verifica **rosse** le nuove prove di regressione (committandole separatamente), poi applica le correzioni `K1–K11`, lancia la suite finale via `gradle-slots` (con `--rerun` dopo ogni task di test + `:app:assembleDebug :app:processReleaseManifest` + `:app:assembleProva`), aggiorna `docs/piano-4.0/F4a2-report.md` e fai **`git push origin f12/4a2-consenso-dalle-app`** (mai su `main`).

---

## Correzioni obbligatorie (K1–K11)

### K1 [Bloccante · Sol #1/#4 + Opus #1/#4] — Isolare `spend-cap-daily` da Profilo (`UpdatesRoute`) e dalla «finestra globale» di Ricerca
- **Problemi:**
  1. `UpdatesRoute.kt:81,173` mostra `spend-cap-daily` come «Limite globale salvato» e sceglie `existing` con `maxByOrNull { start }`, sovrascrivendo il tetto di Consumi quando l'utente salva «Limiti globali» nel Profilo (e viceversa «Nessuno» in Consumi cancella il limite salvato nel Profilo).
  2. `BudgetLedger.reserve`, `DurableFoundation.backgroundBudgetReason` e `ResearchScheduler` contavano `spend-cap-daily` come «finestra globale presente», sbloccando aggiornamenti automatici della ricerca o chat fuori dalla finestra di Profilo.
- **Correzione:**
  - Condividi `const val USER_DAILY_CAP_ID = "spend-cap-daily"` (es. in `BudgetLedger.kt`, usato da `SpendCapCoordinator`, `UpdatesRoute`, `ProfileViewModel`, `DurableFoundation`, `ResearchScheduler`).
  - In `UpdatesRoute.kt` e `ProfileViewModel.kt`: escludi `id == USER_DAILY_CAP_ID` sia dall'elenco visualizzato sia dalla scelta di `existing`, e seleziona `existing` per id esplicito (`profile-global` / `profile-background`) anziché `maxByOrNull { start }`.
  - In `BudgetLedger.reserve`, `DurableFoundation.backgroundBudgetReason` e `ResearchScheduler`: tratta `USER_DAILY_CAP_ID` come **vincolo puramente additivo**:
    - per stabilire se esiste una finestra globale di Ricerca / Profilo (`researchGlobals = dao.caps().filter { !it.backgroundOnly && it.id != USER_DAILY_CAP_ID }`), ignora `USER_DAILY_CAP_ID`!
    - se `researchGlobals` è vuoto (nessun limite Profilo) e `!request.background && request.allowUncappedForeground`, il foreground è ammesso ma applica comunque `USER_DAILY_CAP_ID` se presente in finestra;
    - se `researchGlobals` è NON vuoto (es. Profilo ha un limite futuro o scaduto), `USER_DAILY_CAP_ID` NON sostituisce la finestra globale mancante (resta `NO_GLOBAL_WINDOW`);
    - per il background research, `USER_DAILY_CAP_ID` da solo non abilita mai la finestra globale (`NO_BUDGET_WINDOW` resta fermo senza un `profile-global` attivo), ma se il background parte con un `profile-global` attivo, `USER_DAILY_CAP_ID` vale come tetto additivo (e se esaurito, `futureBudgetEligibility` programma la riprova al termine della finestra giornaliera `end` senza applicare `UNKNOWN_PRIOR_TOKENS` a un cap con `tokens == Long.MAX_VALUE`).
- **Prove:** (a) Consumi → Profilo → salvataggio globale → modifica/rimozione in Consumi: entrambe le righe restano distinte e intatte; (b) prima, durante e dopo una finestra globale di Profilo con AI-06 acceso: AI-06 non sblocca mai background research né chat fuori finestra Profilo.

### K2 [Grave · Sol #5 + Opus #2/#3] — Eliminare il fallback fittizio da 128k token (`FOREGROUND_REQUEST_CAP_BOUNDS`): ammissione «solo richieste» reale in `BudgetLedger`
- **Problemi:**
  1. `FOREGROUND_REQUEST_CAP_BOUNDS` inventava `128_000` token senza validazione e faceva passare chiamate senza bounds anche quando era attivo un `profile-global` a token finito (creando `OVERRUN` e false coperture `UNCERTAIN`).
  2. Con AI-06 acceso, qualsiasi chiamata senza `max_completion_tokens` (`attempt.maxOutputTokens == null`, es. retry OpenRouter) veniva negata con `UNBOUNDED_INPUT` anche a tetto lontano.
- **Correzione:**
  - **Rimuovi completamente** `FOREGROUND_REQUEST_CAP_BOUNDS` e `foregroundFallbackBounds` da `SpendCapCoordinator` e `RuntimeBudgetCoordinator`.
  - In `BudgetLedger.reserve(...)`: calcola `val needsTokenOrMoneyBounds = caps.any { it.tokens < Long.MAX_VALUE || it.money != null }`:
    - se `!needsTokenOrMoneyBounds` (tutti i tetti applicabili nella finestra sono **a sole richieste**, es. il solo `USER_DAILY_CAP_ID`): non richiedere `inputTokenBound` né `outputTokenBound` (passa anche se `maxOutputTokens == null`!), controlla `Math.addExact(usedRequests, 1) > cap.requests` → `deny("CAP_EXCEEDED")`, e registra `reservedTokens = 0`, `reservedMoney = null`, `chargedTokens = 0` mantenendo `state = "UNCAPPED_UNKNOWN"` quando manca `usage` osservato (così un futuro tetto a token finito non scambia mai quel tentativo per una copertura verificata!).
    - se `needsTokenOrMoneyBounds == true` (c'è almeno un tetto a token o denaro attivo): applica **identica** la vecchia guardia fail-closed (`UNBOUNDED_INPUT` se mancano bounds validati o `maxOutputTokens == null`).
  - Controlla che `RuntimeBudgetCoordinator.Adapter.beforeAttempt` passi `valid?.inputTokens` / `valid?.totalOutputTokens` senza forzare rifiuto prima di `ledger.reserve` (il rifiuto `UNBOUNDED_INPUT` lo decide `ledger.reserve` quando `needsTokenOrMoneyBounds == true`!).
- **Prove:**
  1. AI-06 acceso + `profile-global` a token finito → chiamata con strumenti senza bounds validati negata `UNBOUNDED_INPUT`.
  2. AI-06 acceso (da solo) + tentativo con `maxOutputTokens == null` → ammesso finché sotto cap, bloccato `CAP_EXCEEDED` al 100%.
  3. AI-06 acceso + risposta priva di `usage` → poi togli AI-06 e configuri un tetto a token finito → la storia senza `usage` resta `UNCAPPED_UNKNOWN` (`UNKNOWN_PRIOR_TOKENS`), mai coperta da 128k finti.

### K3 [Bloccante · Sol #2/#8 + Opus #5/#9/#10] — `SpendCapCoordinator`: lock unico, cambio giorno/orologio indietro/fuso dinamico, UI live a mezzanotte ed errori visibili
- **Problemi:**
  1. DataStore scritto prima del lock e `refreshIfDayChanged` che legge `activeLimit` fuori lock → corsa a mezzanotte che può ripristinare il vecchio limite.
  2. Orologio indietro (`now < activeWindowStart`) non rinnova la finestra → `NO_GLOBAL_WINDOW`.
  3. `zone` fissata nel costruttore singleton; ordine invertito in `applyLimit(null)`; `UsageViewModel.setDailyCap` inghiotte `CancellationException` ed errori in `runCatching` lasciando DataStore e ledger disallineati.
  4. `observeStatus()` e `UsageViewModel.todayEvents` restano fermi sul giorno precedente se Consumi resta aperta a mezzanotte.
- **Correzione:**
  - Sostituisci `zone: ZoneId` fisso con `zoneProvider: () -> ZoneId = ZoneId::systemDefault`.
  - Serializza `setDailyRequestCap`, `syncNow` e `refreshIfDayChanged` sotto lo stesso `syncLock`:
    - in `setDailyRequestCap(limit)`: dentro `syncLock`, aggiorna **prima** il ledger (`applyLimitLocked(limit, now, zone)`), e **solo se riesce** persisti su `settingsStore`; su errore Room lascia intatto il valore precedente in DataStore/memoria e lascia propagare l'errore (rilanciando sempre `CancellationException`!) affinché `UsageViewModel` mostri un `FluidInlineMessage` di errore!
    - in `refreshIfDayChanged()`: entra in `syncLock`, **rileggi** il limite autoritativo (es. da `activeLimit` letto dentro `syncLock`, inizializzato da `settingsStore` se non ancora sincronizzato), rinnova la finestra se `now >= activeWindowEnd || now < activeWindowStart || currentZone != activeZone`, e notifica un `dayTick: MutableStateFlow<Long>`!
  - In `observeStatus()` e `UsageViewModel`: combina il flusso con un `dayRolloverFlow` (calcola i ms fino alla prossima mezzanotte + `delay`, più `dayTick` del coordinatore) così con la schermata Consumi aperta a mezzanotte lo stato passa subito alla finestra del nuovo giorno!
- **Prove:** barriere di concorrenza `setDailyRequestCap` (50→5 e 50→null) vs `refreshIfDayChanged` (il 50 non risorge mai); orologio portato indietro (`now < start`); errore Room su `setDailyRequestCap` (mantiene ultimo limite + errore in UI); rollover mezzanotte su `observeStatus()` aperto; verifica esplicita di `NOT_DISPATCHED` (=0), `UNCERTAIN` (=1), `ERROR_OBSERVED` (=1).

### K4 [Bloccante · Sol #3 + Opus #8] — `AssistHistoryStore`: guardia generazionale dentro il consumatore FIFO (zero race con callback sospeso o clock indietro)
- **Problemi:** `record` controllava la guardia fuori FIFO (un callback sospeso prima di `trySend` poteva fare `upsert` dopo `deleteApp`!), dipendeva dall'ora civile `atMillis < cutoff` (vulnerabile a clock indietro) e teneva le chiavi in mappa per sempre.
- **Correzione:**
  - Usa una generazione monotonica per app `appGen: ConcurrentHashMap<String, AtomicLong>` (niente clock civile!):
    - `record(entry)` (non bloccante) cattura subito `val seenGen = generationOf(entry.app)` e accoda `Op.Record(entry, seenGen)` nella FIFO.
    - `beginForget(pkg)` incrementa `revoking[pkg]` e incrementa `generation[pkg]` (invalidando istantaneamente qualsiasi `Op.Record` catturato prima!).
    - `deleteApp(pkg)` entra nella stessa FIFO e, dopo `dao().deleteByApp(pkg)`, porta `minAcceptedGen[pkg] = currentGen(pkg)`.
    - `endForget(pkg, isAllowed)` decrementa `revoking[pkg]` e registra `awaitingReauth[pkg] = isAllowed` (funzione che interroga `host.consents.appConsent(pkg) == Allowed`).
    - **DENTRO il consumatore FIFO** (stesso thread seriale di `DeleteApp`), prima di `dao().upsert(...)`:
      1. se `revoking(app) > 0` → scarta + nota diagnostica `"assist_history: voce scartata durante Dimentica"` (senza testo utente);
      2. se `seenGen < minAcceptedGen(app)` → scarta + nota diagnostica;
      3. se `awaitingReauth[app]` è presente: se `!isAllowed()` → scarta + nota diagnostica; se `isAllowed()` → rimuovi `awaitingReauth.remove(app)` (pulisce la mappa!) e salva normalmente!
    - Anche per `Op.Record` catturati DOPO `beginForget` mentre una chiusura concorrente finisce subito dopo `endForget`: finché il consenso è ancora revocato (`!isAllowed()`), il punto 3 la scarta sul consumatore FIFO!
- **Prove:**
  1. Callback di `record` sospeso prima dell'accodamento mentre `forgetApp` completa `DELETE`, poi riparte → la voce NON riappare.
  2. Clock portato indietro di 2 ore dopo `forgetApp`, poi l'utente ri-autorizza l'app e fa una nuova domanda → la nuova voce si salva!
  3. Sessione concorrente che consegna la voce dopo `endForget` con consenso ancora revocato → scartata e tracciata in `diagnostics` (senza testo utente).

### K5 [Grave · Sol #6] — Validazione rigorosa nel dialogo «Altro…» del tetto in `UsageRoute.kt`
- **Problema:** testo vuoto, `-1` o overflow intero passavano `null` a `setDailyCap`, disattivando silenziosamente un tetto attivo!
- **Correzione:** accetta solo `"0"` (esplicito → toglie il tetto `null`) oppure un intero valido in `1..100_000`. Su stringa vuota, negativa, non numerica o fuori range: NON chiudere/non chiamare `setDailyCap`, conserva il limite attivo e mostra un messaggio d'errore chiaro nel dialogo!
- **Prova:** con tetto `20` attivo, invio di `""`, `"-1"`, `"abc"`, `"999999999999"` mantiene il tetto a `20` e mostra errore; `"0"` lo rimuove.

### K6 [Grave · Sol #7 + Opus #6] — Revoche resilienti alla chiusura pagina e gestione errori nei ViewModel (mai crash!)
- **Problemi:** uscire dalla pagina durante una revoca annullava `viewModelScope` lasciando `forgetApp` a metà (consensi tolti, ricordi mai rimossi!); un errore DB/vault in `AssistAppsViewModel`, `FromAppsViewModel` o `UsageViewModel` faceva crashare l'app!
- **Correzione:**
  - In `AssistRevocationCoordinator`: esegui le revoche confermate dentro `withContext(NonCancellable)` (o scope applicativo `SupervisorJob() + Dispatchers.IO` atteso dal chiamante) così la distruzione del ViewModel non tronca mai una revoca già confermata!
  - In `forgetApp(pkg)`: esegui **tutti** i passi (`host.forget`, `historyStore.deleteApp`, `onForgetChats`, `memoryRepository.forgetFromApp`, `memoryRepository.setAppBlocked(false)`) raccogliendo eventuali errori in ciascun passo e completando comunque i passi successivi, poi segnala l'eventuale errore parziale al chiamante (senza testo utente).
  - In `AssistAppsViewModel`, `FromAppsViewModel`, `UsageViewModel`: gestisci sempre le eccezioni nelle azioni utente (rilanciando `CancellationException` solo se lo scope muore) esponendo `actionError: String?` reso in UI con `FluidInlineMessage(..., tone = FluidTone.Error)` e pulsante per chiudere l'avviso.
- **Prove:** (a) cancellazione `viewModelScope` con DAO sospeso su `deleteByApp` → `forgetApp` completa comunque tutti i passi (hook + ricordi + reset blocco); (b) DAO che lancia `SQLiteException` su `deleteByApp` → nessun crash, ricordi dell'app rimossi comunque e `actionError` esposto dal ViewModel!

### K7 [Medio · Opus #7] — Sbloccare un'app torna a `NotAsked` («Da chiedere»), mai `Allowed`
- **Problema:** spegnere «Blocca app» chiamava `host.setBlocked(pkg, false)` che imposta `Allowed` (concedendo silenziosamente anche le domande in sottofondo P-16!).
- **Correzione:** in `AssistAppsViewModel.setBlocked(pkg, blocked)`: `true` → `host.setBlocked(pkg, true)`; `false` → `host.setAppConsent(pkg, AiAssistConsentState.NotAsked)`!
- **Prova:** bloccare poi sbloccare un'app la riporta a `NotAsked` e una domanda `Background` resta rifiutata (`consent_required`).

### K8 [Medio · Sol #9] — `revokeSourceGrant`: una sola cancellazione ricordi sotto il mutex di `ResearchSources`
- **Problema:** `ResearchSources.revoke` già chiama `memoryRepository.forgetFromGrant(grantId)` sotto mutex, e `AssistRevocationCoordinator` la ripeteva una seconda volta fuori mutex!
- **Correzione:** in produzione, `AssistRevocationCoordinator.revokeSourceGrant` delega a `ResearchSources.revoke(grantId)` senza ripetere una seconda `forgetFromGrant` fuori mutex (se nei test si usa una lambda custom che non tocca la memoria, tienilo esplicito solo nella fixture di test, e aggiungi una prova sul **vero `ResearchSources.revoke`** verificando che `forgetFromGrant` parta una volta sola, invalidi cache/ricevute e non tocchi una generazione riconnessa!).

### K9 [Medio · Sol #10 + Opus #12] — Reattività live dei consensi e stato `Unreadable` in `AssistAppsViewModel`
- **Problema:** (a) consensi modificati esternamente da `AssistGateActivity` su `SharedPreferences` non si riflettevano finché «App che usano PampAI» restava aperta; (b) con vault `Unreadable`, `observeBlockedApps()` emetteva insieme vuoto facendo apparire acceso «Può proporre ricordi»!
- **Correzione:**
  - In `AssistAppsViewModel`: ascolta le modifiche delle `SharedPreferences` (`PampaiAssistHosting.CONSENTS`) tramite `OnSharedPreferenceChangeListener` (rimosso in `onCleared`) per aggiornare reattivamente la UI anche quando `AssistGateActivity` cambia un consenso; aggiungi anche un `refresh()` richiamabile al `ON_RESUME`.
  - Osserva `memoryRepository.observeVaultProblem()` in `AssistAppsViewModel`: quando il vault è illeggibile (`problem != null`), marca `memoryAvailable = false` sulla UI disabilitando l'interruttore «Può proporre ricordi» con sottotitolo «Memoria temporaneamente non disponibile».
  - Usa una query aggregata `COUNT(*) ... GROUP BY app` su `AssistHistoryDao` invece di caricare tutti i testi di `observeAll()` dentro `AssistAppsViewModel`!
- **Prove:** test sul **vero `AssistAppsViewModel`** sottoscritto: (a) cambio esterno su `SharedPreferences` aggiorna subito lo `StateFlow`; (b) vault `Unreadable` imposta `memoryAvailable = false`.

### K10 [Medio · Sol #11] — `MainActivity.entryOf` protetto fin dalla prima lettura + sopravvivenza a rotazione durante `DataStartup` lento
- **Problema:** (a) `entryOf` leggeva gli extra prima dei `runCatching` (esposto a `BadParcelableException`); (b) ruotare durante `DataStartup` prima della composizione di `PampaiRoot` perdeva l'extra già rimosso dall'`Intent`!
- **Correzione:**
  - Avvolgi l'intera estrazione degli extra in `entryOf(intent)` in `runCatching` (su eccezione ripulisce gli extra dell'`Intent` con `intent.replaceExtras(null as Bundle?)` e ritorna `null`, mai crash!).
  - Conserva `EntryRequest` pendente in un piccolo `EntryHolderViewModel` (o `ViewModel` di Activity che sopravvive alla rotazione) finché `PampaiRoot` non lo consuma (al consumo lo marca `consumedStamp` nel ViewModel): così la rotazione durante `DataStartup` lento NON perde il deep-link, e la rotazione dopo il consumo NON lo riattiva!
- **Prove:** `MainEntryTest` con `Intent` avvelenato (`BadParcelableException` → `null`, nessun crash) + prova di conservazione del pending attraverso rotazione prima del consumo e non-ripetizione dopo il consumo.

### K11 [Basso · Sol #12 + Opus #11/#12/#13] — Sicurezza «Apri in `<app>`» e igiene UI 4.0
- **`SafePageAddress`:** valida sullo **stesso `android.net.Uri`** usato per l'`Intent` (`scheme` consentito, `host` non vuoto, `userInfo == null`, porta valida `in 1..65535` o `-1`, nessun carattere di controllo anche sul path/query decodificati, allineato ad `AiAssistModel.kt:270-284`) e aggiungi `Intent.addCategory(Intent.CATEGORY_BROWSABLE)`. Per voci `untrusted == true`, ometti il pulsante «Apri in `<app>`» (massima coerenza con Promessa 6!). Aggiungi test sull'`Intent` costruito (`action`, `data`, `package`, `categories`, rifiuto `user@not_a_host`, porta `99999`, `%0A` codificato, voce `untrusted`).
- **Igiene UI 4.0:** usa `FluidStatusBadge` di `engine-ui` per il badge «In sottofondo»; rimuovi le azioni duplicate tra top-bar e riga chip in «Dalle app» e il doppio nome app in «App che usano PampAI»; rinomina «PampAI (chat)» in «PampAI» in `UsageViewModel` e chiarisci in una breve riga di sottotitolo che il tetto giornaliero conta i tentativi verso i servizi IA.

---

## Verifica finale obbligatoria sulla VM Cloud (`gradle-slots`)

1. Prove rosse committate prima → correzioni `K1–K11` → suite completa via `gradle-slots`:
   - `:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:processReleaseManifest --max-workers=2`
   - `:app:assembleProva --max-workers=2` (verifica R8 completo + `lintVitalProva`!)
2. Verifica diretta di TUTTI i `TEST-*.xml` nei 3 moduli (0 fallite, 0 errori, 0 saltate, 0 stale rispetto all'ultimo commit di codice), `7.json`/`8.json`/`9.json`/`10.json` intatti, `git diff -- engine engine.properties` vuoto, sottomodulo pulito a `31ca700`.
3. Aggiorna `docs/piano-4.0/F4a2-report.md` (sezione «Correzioni giro 1 · K1–K11» con tabella esito, nuove prove, nuovi conteggi XML, stato R8) e fai **`git push origin f12/4a2-consenso-dalle-app`** (mai su `main`!).
