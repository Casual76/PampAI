# F12.pampai.4d · Verifica giro 1 — Critico indipendente #1 (Gemini 4 Neon xhigh)

- **Sottofase:** F12.pampai.4d («Mail e le domande non fidate, M-15 / P-02»)
- **Worktree:** `D:\t3-worktrees\pampai\f12-4d` (audit in sola lettura; nessuna modifica a produzione o test)
- **Ramo:** `f12/4d-mail-non-fidate`
- **Intervallo esaminato:** `a2452529e367dcd8df05ef3a2d640b36d89f917d..f00b0a275c4fe0834764d15f5a80b6caf5ad3afe` (`a245252..f00b0a2`, 4 commit, 24 file)
- **Stato esecuzioni:** **Gradle NV · dispositivo NV** (nessuna build, nessun test e nessun emulatore lanciato in questa verifica; i 1.226/1.226 esiti `--rerun` sono quelli dichiarati in `F4d-report.md`). `local.properties` e segreti mai letti né stampati.
- **Esito:** **SI UNISCE** (**0 Bloccanti**, **6 Non bloccanti**)

---

## 1. Sintesi dell'audit

L'implementazione soddisfa in modo solido e coerente tutti i vincoli non negoziabili e i requisiti funzionali del brief (`docs/piano-4.0/F4d-brief.md`) e del piano (`docs/piano-4.0/piano.md`, M-15, P-02, AI-50..52, PA-24, C3, SEC-35, PA-22).

Non sono emersi difetti **Bloccanti**:
- Il muro di sicurezza per `untrusted == true` (M-15) è applicato a più livelli indipendenti (`AiAssistHost`, `FluidUntrusted`, `AiAssistToolRules`, `AssistToolTable`, `AssistCatalog`, `AssistToolGuard`, `RemoteTool`, `AssistExecutor`, `AssistConfirmationBroker`, `AiAssistHost.SessionSink`, `FromAppsRoute`).
- Le scritture confermate dell'app chiamante (`allowConfirmedWrites`) sono correttamente confinate alle sole domande fidate, in primo piano, senza chat e con conferme consentite, escludendo in modo fail-closed scritture non confermate, `longRunning`, altre app, strumenti locali/telefono/memoria, fonti protette (`ClasseViva`, `Fluidify`, C3) e `WebTools` per Pampa Mail e le sue varianti `.debug`/`.dev` (AI-52).
- La concorrenza in `AssistConfirmationBroker` (`duringConfirmation` esterno al `Mutex` FIFO, `coroutineScope` attorno al timer di ripiego e all'attesa, chiusura idempotente nel `finally`) e la correlazione `Job -> operationId -> title` in `AssistExecutor.ConfirmedOperations` sono prive di race critiche, leak di `confirming` o contaminazioni tra chiamate parallele.
- L'isolamento da `PampaiConfirmationGate` e `trustedActions` è mantenuto su tutti i percorsi raggiungibili.
- Manifest, componenti non esportati, extra minimi negli `Intent`/`PendingIntent` (SEC-35), caricamento pigro in `PampaiApplication` (PA-22) e vincoli d'integrità git/engine/Room sono tutti rispettati.

I 6 rilievi **Non bloccanti** riguardano difese in profondità aggiuntive, micro-rifiniture del ciclo di vita della finestra/notifica di ripiego e piccole lacune di copertura dei test.

---

## 2. Verifica puntuale per area

### 2.1 Sicurezza M-15 / P-02 / `untrusted` / AI-52 / PA-24 / C3

| Controllo | File e righe | Esito |
|---|---|---|
| Blocco `tools = none`, `untrusted`, `!allowsActions`, `!allowsConfirmations` | `core-assistant/.../assist/AssistToolTable.kt:71-73, 94-96` | OK |
| Catena wrapper fail-closed (`IdentityHashMap`, profondità ≤ `MAX_DEPTH = 8`, `chain.all { it.needsConfirmation }`, `chain.none { it.longRunning }`) | `core-assistant/.../assist/AssistToolTable.kt:97-105, 137-148` | OK |
| Solo `RemoteTool` di proprietà del chiamante (`authority` **e** `packageName` dal sistema); mai strumenti locali/telefono/memoria/altre app | `core-assistant/.../assist/AssistToolTable.kt:98-99, 130-134` | OK |
| Esclusione scritture non confermate (`!needsConfirmation`), lavori lunghi (`longRunning`), gruppi mancanti/vuoti/ciclici (`validGroupChain`) | `core-assistant/.../assist/AssistToolTable.kt:101-105, 116-127` | OK |
| Regola Pampa Mail `AI-52`: `WebTools` vietati per `dev.pampa.mail`, `.debug`, `.dev` sia fidati sia non fidati + regola di sistema `RULES_MAIL` | `core-assistant/.../assist/AssistToolTable.kt:82, 112-113`; `AssistExecutor.kt:1206, 1422-1424` | OK |
| Doppio filtro catalogo (`AssistCatalog.registry`, prima degli involucri `rules.registry` -> `TracedTool`) + guardia `prepareToolExecution` (`AssistToolGuard`) | `core-assistant/.../assist/AssistCatalog.kt:27-38, 49-59` | OK |
| Calcolo `allowConfirmedWrites`: mai in `Background`, mai con `chat != null`, mai `untrusted`, mai con `tools = none` | `core-assistant/.../assist/AssistExecutor.kt:281-282, 288` | OK |
| `AssistConfirmationBroker.ask` rifiuta sotto `FluidUntrusted.current()` chiamando `refused(Use.Confirmation, "conferma")` prima di `sink` e UI | `core-assistant/.../assist/AssistConfirmationBroker.kt:123-126` | OK |
| Fonti protette C3 (`ClasseViva`, `Fluidify`) bloccate in `AssistToolTable` e mantenute su `assistCallerSet` (`AssistCallerReadBridgeCalls`, sola lettura) in `prepareHost` | `core-assistant/.../assist/AssistToolTable.kt:100`; `bridge/RemoteCatalogs.kt:158-159, 182-192` | OK |
| Ponte app non protette (`assistAppSet` + `AssistCallerAppBridgeCalls`): flag grezzi mai abbassati (`flaggedForAssist`), letture protette da `AssistCallerReadBridgeCalls` (Promessa 3 / job inatteso annullato), scritture solo confermate e non lunghe in entrambi i cataloghi | `core-assistant/.../bridge/RemoteCatalogs.kt:203-225`; `bridge/SourceBridgePolicy.kt:199-234` | OK |
| PA-24 (`ProvaWrites`): `ProvaWrites.guard` esterno e `ProvaWrites.offered` bloccano le scritture verso `dev.pampa.mail` reale in `testBuild`, consentendole su `dev.pampa.mail.debug` | `core-assistant/.../bridge/RemoteCatalogs.kt:211-212`; `bridge/ProvaWrites.kt:46-51, 92-121` | OK |

### 2.2 Concorrenza, timeout, cancellazione, ricevute e isolamento

- **`duringConfirmation` vs `Mutex` (`AssistConfirmationBroker.kt:127-129`):** `sink.duringConfirmation` avvolge `mutex.withLock`. L'attesa in coda su `Mutex` FIFO è già contabilizzata nella pausa dell'ospite (`confirming` è un contatore in `AiAssistHost.kt:2194, 2223`); se una chiamata viene cancellata mentre è in coda, `mutex.withLock` lancia `CancellationException` senza invocare `presenter.present`, e il `finally` di `duringConfirmation` chiama sempre `sink.confirmationDone()`.
- **Race `markShown` / timer `fallbackDelayMillis` / `resolve` / `dismiss` (`AssistConfirmationBroker.kt:144-170`):**
  - Transizione atomica su `Slot.state` (`PENDING -> SHOWN` vs `PENDING -> FALLBACK`).
  - Poiché `fallback` è figlio del `coroutineScope` (righe 144-158) e `presenter.dismiss(request)` sta nel `finally` esterno (riga 169), la concorrenza strutturata garantisce che `showFallbackNotification` (non sospendente) termini sempre **prima** che `dismiss` venga eseguito, anche su timeout o cancellazione. Nessuna notifica può restare orfana.
  - Verifica dei token con `MessageDigest.isEqual` (`AssistConfirmationBroker.kt:193-199`) e consumo singolo via `CompletableDeferred.complete` (`:186`).
  - Micro-rifiniture non bloccanti su `fallback` e `markShown` tardivo: vedi rilievi **N3** e **N4**.
- **Budget e timeout (`AssistExecutor.kt:1103-1120`, `AiOrchestrator.kt:2004-2009`, `AiAssistHost.kt:2185-2243`):**
  - Con `hasConfirmableTools == false`, `config(...)` è identico al bit rispetto a prima.
  - Con `hasConfirmableTools == true`: `totalBudgetMillis = total + 120_000L` (pari al tetto cumulativo `AiAssistLimits.confirmMillis`), `confirmationTimeoutMillis = 60_000L`, mentre `toolTimeoutMillis` e `finalReserveMillis` restano calcolati su `total`.
  - Verificati i casi con 1 conferma, 2 conferme sequenziali e 2 conferme parallele nello stesso giro (`confirmationsInRound = 2` -> `toolTimeoutMillis = minOf(work + 120_000L, budgetRemaining - finalReserve)`): l'orchestratore non tronca prematuramente lo strumento durante le pause legittime, mentre il watchdog di `AiAssistHost` continua a far rispettare `call.timeoutMillis` sul lavoro attivo e `120 s` cumulativi sulle conferme. (Piccolo dettaglio di disallineamento potenziale se il broker avesse `timeoutMillis != DEFAULT_TIMEOUT_MILLIS`: vedi **N5**.)
- **Correlazione ricevute (`AssistExecutor.kt:315-325, 368-381, 1128-1180`):**
  - In `AiOrchestrator.executeParallel` (`AiOrchestrator.kt:2068-2072`), `prepareToolExecution` e `tool.run` (attraverso `TracedTool -> Guarded -> RemoteTool -> host.confirm -> ctx.confirm -> confirmOverride`) girano nella medesima coroutine (`TimeoutCoroutine`, stesso `Job`). Due chiamate parallele nello stesso giro — anche allo **stesso** tool — hanno due `TimeoutCoroutine`/`Job` distinti e due `operationId` distinti: nessuna cross-contaminazione dei titoli.
  - Se l'utente rifiuta o la conferma scade, `confirmed.confirmed(...)` non viene chiamato (`confirmed.take(operationId)` torna `null`) e inoltre `receiptOf` scarta `confirmation_not_granted` e `actions_disabled`: zero ricevute per operazioni non eseguite.
  - Se lo strumento confermato fallisce (`ERROR`), torna `UNCERTAIN` o va in timeout dopo aver attraversato il ponte, `receiptOf` emette rispettivamente `OutcomeFailed` / `OutcomeUncertain` con riga redatta tramite `AiAssistRedaction.scrub` (e nuovamente redatta/ripulita da `SessionSink.receipt`).
- **Isolamento da `PampaiConfirmationGate` e `trustedActions` (`PampaiToolContext.kt:97, 135-145`; `AssistExecutor.kt:315-325`):**
  - Con `allowConfirmedWrites == true`, `confirmOverride` intercetta tutte le chiamate in `confirmSafety` senza mai toccare `gate` né `trustedActions`. (Per il blindaggio strutturale anche quando `allowConfirmedWrites == false`, vedi rilievo **N2**.)

### 2.3 Lifecycle Android, UI, BAL e SEC-35

- **Manifest (`app/src/main/AndroidManifest.xml:170-180`):** `AssistConfirmActivity` (`exported="false"`, `excludeFromRecents="true"`, `noHistory="true"`, `taskAffinity=""`, `Theme.PampAI.Transparent`) e `AssistConfirmActionReceiver` (`exported="false"`). Nessun nuovo permesso aggiunto.
- **SEC-35 (`AssistConfirmationBroker.kt:42, 204`; `AssistConfirmActivity.kt:128-131`; `AssistConfirmActionReceiver.kt:37-42`; `AndroidAssistConfirmationPresenter.kt:62-75`):** `toString()` neutro; negli `Intent` e nei `PendingIntent` viaggiano solo `id`, `token` e (per il receiver) `confirmed`; notifica con `VISIBILITY_PRIVATE` e `publicVersion` priva di oggetto/destinatari; nessun log nuovo.
- **PA-22 (`PampaiApplication.kt:69-73`; `AssistHostSource.kt:38, 48`; `AssistConfirmModule.kt:19-25`):** `assistConfirmations()` usa `lazy { EntryPointAccessors.fromApplication(...).confirmations() }` senza nuovi campi `@Inject` in `PampaiApplication` e senza aprire Room.
- **Doppio tap / Back-press / chiusura esterna (`AssistConfirmActivity.kt:56-113`):**
  - Doppio tap protetto sia dal clearing locale (`request = null; token = null` in `close()`) sia dal completamento singolo su `CompletableDeferred` nel broker.
  - Back-press e tap fuori dal dialog chiamano `onCancelListener -> answer(false)` (`REJECTED`).
  - `onDestroy()` azzera i listener e chiude il `dialog` senza mai chiamare `answer(false)` (niente auto-rifiuto né `WindowLeaked`).
  - Osservazione reattiva di `broker.active` su `Dispatchers.Main.immediate`: risoluzione da notifica, scadenza o cancellazione dall'app chiudono subito la finestra sul thread principale.
  - Fragilità su cambio configurazione per via di `setIntent(Intent(intent?.action))`: vedi rilievo **N1**.
- **Notifica di ripiego (`AndroidAssistConfirmationPresenter.kt:36-87, 111-120`):** canale `pampai_assist_confirm` `IMPORTANCE_HIGH`, `CATEGORY_MESSAGE`, `PRIORITY_HIGH`, `BigTextStyle`, `setAutoCancel(true)`, `setOnlyAlertOnce(true)`, `PendingIntent` espliciti sul pacchetto con `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT` e `requestCode` distinti per slot `(0, 1, 2)` e `id` senza overflow (`(id and 0x0FFF_FFFF) * 3 + slot`), tutto in `runCatching` (tollera `POST_NOTIFICATIONS` negato / `SecurityException`), cancellazione in `dismiss(request)`. Per `deleteIntent` e notifiche residue post-crash: vedi **N4**.
- **`FromAppsRoute.kt:474-476, 499-507, 528-553`:** badge `FluidStatusBadge("Non fidata", FluidTone.Warning, testTag("from-apps-untrusted-${entry.requestId}"))` su voci v3 `untrusted == true`; `safeUri = null` nasconde «Apri in `<app>`»; domanda, risposta e ricevute rese con `Text` semplice senza link cliccabili né immagini remote.

### 2.4 Qualità delle prove e controlli d'integrità

- **Controlli meccanici eseguiti sul worktree:**
  - `git diff --check a245252..f00b0a2`: pulito (nessun errore di whitespace/merge).
  - `git -C engine rev-parse HEAD` e `git submodule status engine`: esattamente `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (non modificato).
  - `git diff a245252..f00b0a2 -- engine engine.properties docs/piano-4.0/piano.md core-assistant/schemas`: vuoto (tutti intatti; schemi Room `7..13.json` presenti e invariati).
  - Nomi dei 32 nuovi `@Test` (24 in `AssistMailAndConfirmationTest`, 7 in `AssistConfirmActivityTest`, 1 in `AssistMailUiTest`): **tutti `< 50` caratteri** (massimo 34: `noConfirmedWritesOutsideForeground` e `receiptsUncertainAndFailedRedacted`).
  - Modifica a `AssistExecutorTest.contextIsAssistSurface` (`:113-118`): legittima e coerente col nuovo contratto `.4d` (`actionsEnabled = allowConfirmedWrites` in primo piano fidato senza chat), con i casi negativi verificati in `noConfirmedWritesOutsideForeground`.
- **Qualità delle 32 prove:** nessun test vacuo o tautologico; coprono end-to-end `AiAssistHost` + `AiAssistHostProvider` + `AssistExecutor` + `prepareHost` + Room (`assist_history` e `assist_chats`) + Robolectric (`AssistConfirmActivity`, `AssistConfirmActionReceiver`, `AndroidAssistConfirmationPresenter`) + Compose (`FromAppsScreen`). Alcune piccole lacune di copertura sono elencate nel rilievo **N6**.

---

## 3. Rilievi

### Bloccanti

*Nessuno.*

### Non bloccanti

#### N1 — `AssistConfirmActivity.onCreate`: `setIntent(...)` svuota gli extra senza salvare `(id, token)` in `onRetainNonConfigurationInstance()`
- **File:** `app/src/main/kotlin/dev/pampa/pampai/assist/AssistConfirmActivity.kt:39-48`
- **Dettaglio:** `onCreate` legge `EXTRA_ID` e `EXTRA_TOKEN` da `intent` e subito dopo chiama `setIntent(Intent(intent?.action))` per ripulire l'intent dell'istanza, senza conservare `(id, token)` in `onRetainNonConfigurationInstance()`.
- **Impatto:** Su Android AOSP stock (`ActivityThread.handleRelaunchActivityInner`), una rotazione ricrea l'Activity passando `ActivityClientRecord.intent` (che `Activity.setIntent` non modifica), quindi su dispositivo reale la rotazione conserva gli extra per un dettaglio interno del framework (che peraltro contraddice il commento «il gettone non resta in giro»). Tuttavia, su qualunque percorso di ricreazione che legge `getIntent()` — in primis `ActivityController.configurationChange()` / `recreate()` in Robolectric — `onCreate` trova `id = -1, given = null` e chiama subito `finish()`: poiché `onResume()` aveva già invocato `markShown` prima della rotazione, la notifica di ripiego resta soppressa e l'app chiamante rimane in attesa fino al timeout di 60 s (fail-closed, nessuna scrittura eseguita).
- **Suggerimento:** Sovrascrivere `onRetainNonConfigurationInstance()` restituendo `request?.id?.let { id -> token?.let { t -> id to t } }` (solo RAM in-process, mai serializzato in `Bundle`/Binder, zero impatto SEC-35) e leggerlo da `lastNonConfigurationInstance` in `onCreate` prima di ricadere su `intent`.

#### N2 — Isolamento strutturale di `Surface.ASSIST` da `PampaiConfirmationGate` quando `allowConfirmedWrites == false` e simmetria del controllo `authority` in `confirmOverride`
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:315-325`; `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/PampaiToolContext.kt:135-145`
- **Dettaglio:**
  1. Quando `allowConfirmedWrites == false` (`Background`, `untrusted`, `chat != null`, `tools = none`), `AssistExecutor` passa `confirmOverride = null`. In `PampaiToolContext.confirmSafety`, `confirmOverride == null` ricade su `gate.ask(tool, title, detail)` (il `PampaiConfirmationGate` della chat principale, comprensivo di `trustedActions`). Oggi nessun tool ammesso in `Surface.ASSIST` può raggiungere quel ramo (`RemoteTool` passa da `requireActions()` che blocca con `actionsEnabled == false`; `ricorda` è escluso da `AssistToolTable` e `AiAssistToolRules`), quindi il percorso non è sfruttabile.
  2. In `AssistExecutor.kt:317`, `confirmOverride` controlla `owner == null || owner.packageName != call.caller.packageName`, ma non ricontrolla `owner.authority != call.caller.toolsAuthority || SourceBridgePolicy.protectedSource(owner)` (già verificati da `AssistCatalog` e `AssistToolGuard`).
- **Suggerimento:** Passare `{ _, _, _ -> ConfirmationOutcome.REJECTED }` (o rifiutare in `PampaiToolContext.confirmSafety` quando `surface == Surface.ASSIST && confirmOverride == null`) e verificare anche `owner.authority != call.caller.toolsAuthority || SourceBridgePolicy.protectedSource(owner)` dentro `confirmOverride`, così l'isolamento da `PampaiConfirmationGate` e la simmetria con `AssistToolTable.isConfirmedCallerWrite` siano garantiti per costruzione.

#### N3 — Micro-race tra `resolve` e timer di ripiego (`fallback`) e gestione di `markShown` tardivo (> 400 ms)
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistConfirmationBroker.kt:145-151, 189-191`
- **Dettaglio:**
  1. A riga 148, la coroutine `fallback` verifica `current.state.compareAndSet(PENDING, FALLBACK) && slot.get() === current` ma non `!current.answer.isCompleted`: se una risposta arriva a ~400 ms prima che `fallback.cancel()` venga elaborato su `Dispatchers.IO`, `showFallbackNotification` può scattare per un istante (breve ping/heads-up) prima di essere subito cancellata da `presenter.dismiss(request)` nel `finally` esterno.
  2. Se su un dispositivo carico `AssistConfirmActivity` impiega > 400 ms a raggiungere `onResume`, il ripiego posta la notifica (`state = FALLBACK`) e `shown(current)` (`compareAndSet(PENDING, SHOWN)`) fallisce senza rimuovere la notifica ormai superflua sopra il dialog già aperto (verrà rimossa alla risposta o al timeout).
- **Suggerimento:** Aggiungere `&& !current.answer.isCompleted` a riga 148; valutare in `shown(current)` l'eventuale cancellazione della sola notifica se lo stato precedente era `FALLBACK`.

#### N4 — Swipe-to-dismiss sulla notifica di ripiego e pulizia di notifiche residue post-crash
- **File:** `app/src/main/kotlin/dev/pampa/pampai/assist/AndroidAssistConfirmationPresenter.kt:67-81`; `app/src/main/kotlin/dev/pampa/pampai/assist/AssistConfirmActionReceiver.kt:22-26`
- **Dettaglio:**
  1. La notifica di ripiego non imposta `setDeleteIntent(...)`: se BAL blocca l'Activity e l'utente scarta la notifica con uno swipe invece di toccare «Annulla», il broker resta in attesa fino ai 60 s (`TIMEOUT`, fail-closed, nessuna scrittura) tenendo l'app chiamante su «Aspetto la tua conferma».
  2. In `AssistConfirmActionReceiver.onReceive`, `NotificationManager.cancel` viene chiamato solo dentro `if (broker.resolve(id, token, confirmed))`: se il processo di PampAI fosse morto mentre una notifica era nella tendina e l'utente toccasse un tasto in seguito, `resolve` tornerebbe `false` lasciando la notifica stantia nella tendina.
- **Suggerimento:** Aggiungere `setDeleteIntent` verso `AssistConfirmActionReceiver` (`confirmed = false`, con `SLOT_DISMISS = 3` e moltiplicatore `* 4` in `requestCode`), e nel receiver cancellare la notifica anche quando `broker.active.value?.id != id` (senza toccare una richiesta attiva diversa o con token errato).

#### N5 — `AssistExecutor.config` usa `DEFAULT_TIMEOUT_MILLIS` fisso anziché `confirmations.timeoutMillis`
- **File:** `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt:1116`
- **Dettaglio:** `confirmationTimeoutMillis = AssistConfirmationBroker.DEFAULT_TIMEOUT_MILLIS` (60 s) invece di `confirmations.timeoutMillis`. In produzione coincidono sempre (60 s via `@Inject constructor`), quindi non ha impatto oggi, ma se il timeout del broker venisse configurato diversamente l'orchestratore userebbe un valore disallineato.
- **Suggerimento:** Passare `confirmations.timeoutMillis`.

#### N6 — Piccole lacune di copertura nei test
- **File:** `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/AssistMailAndConfirmationTest.kt:432-446, 474-498`; `app/src/test/kotlin/dev/pampa/pampai/assist/AssistConfirmActivityTest.kt`
- **Dettaglio:**
  1. `confirmPausesHostWatchdog` (`AssistMailAndConfirmationTest.kt:432-446`) usa `timeoutMillis = 3_000L` e `answerDelayMillis = 4_000L`: prova efficacemente la pausa del watchdog dell'ospite (`3 s`), ma poiché `AssistExecutor.config` forza `MIN_BUDGET_MILLIS = 5_000L`, `4_000L` resta sotto il budget base e non esercita davvero lo sforamento coperto da `CONFIRMATION_BUDGET_HEADROOM_MILLIS` (120 s).
  2. `AssistConfirmActivityTest` non copre esplicitamente Back-press / `dialog.cancel()` né `onDestroy()` / cambio configurazione (che avrebbe evidenziato **N1**).
  3. Mancano asserzioni dirette sul prompt di sistema (`RULES_MAIL` / `RULES_BODY_CONFIRMED`), sul caso negativo `chat != null` fidato, sulla cancellazione mentre una seconda conferma è in coda nel `Mutex`, e su due chiamate parallele allo **stesso** nome strumento con titoli distinti.
- **Suggerimento:** Integrare questi casi in un piccolo giro di rifinitura o insieme all'eventuale fix di **N1**–**N4**.

---

## 4. Verdetto finale

**SI UNISCE**

*(Gradle NV · dispositivo NV — verdetto basato su audit statico integrale del diff `a245252..f00b0a2`, del contratto `engine/` R35 `5616b73c` e dei vincoli del brief; resta invariato il requisito di QA su dispositivo Tab S9 con `dev.pampa.mail.debug` per confermare dal vivo BAL, finestra trasparente e notifica heads-up.)*
