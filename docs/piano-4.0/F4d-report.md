# Rapporto F12.pampai.4d — Mail e le domande non fidate (M-15 / P-02)

- **Ramo:** `f12/4d-mail-non-fidate` (da `origin/main` `a2452529e367dcd8df05ef3a2d640b36d89f917d`)
- **Submodule `engine/`:** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (Fluid Engine R35, **non modificato**)
- **Database Room:** resta alla **v13** (nessuna migrazione; schemi `7..13.json` invariati)
- **Protocollo Assist:** invariato (`ASSIST_HOST = 5`)
- **Brief:** `docs/piano-4.0/F4d-brief.md` (§§ 2.A–2.D, § 3)

---

## 1. Commit

| Commit | Contenuto |
|---|---|
| `8c3909a` | `:core-assistant` — tabella (`allowConfirmedWrites`, `isConfirmedCallerWrite`, AI-52), broker `AssistConfirmationBroker`, `confirmOverride` in `PampaiToolContext`/`AssistToolContexts`, `AssistExecutor` (conferme, ricevute, `config` con margine, prompt Mail), ponte delle app non protette (`assistAppSet` + `AssistCallerAppBridgeCalls`), `AssistMailAndConfirmationTest` |
| `8ac5227` | `:app` — `AndroidAssistConfirmationPresenter`, `AssistConfirmActivity`, `AssistConfirmActionReceiver` (non esportati), `AssistConfirmModule` (Hilt), `AssistHostSource.assistConfirmations()`, `PampaiApplication`, manifest, `AssistConfirmActivityTest` |
| `8c21aa0` | `:feature-assistant` — badge «Non fidata» sulle voci v3 di «Dalle app», `AssistMailUiTest` |
| *(questo commit)* | Rapporto `docs/piano-4.0/F4d-report.md` |

---

## 2. File creati e modificati

### `:core-assistant`
- **Creati:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistConfirmationBroker.kt` (`AssistPendingConfirmation`, `AssistConfirmationPresenter`, `AssistConfirmationBroker`)
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/AssistMailAndConfirmationTest.kt`
- **Modificati:**
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistToolTable.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistCatalog.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistToolContexts.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutor.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/tools/PampaiToolContext.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/RemoteCatalogs.kt`
  - `core-assistant/src/main/kotlin/dev/pampa/pampai/core/assistant/bridge/SourceBridgePolicy.kt`
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/AssistTestKit.kt` (`ExecutorKit` accetta il broker)
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/files/AssistFileTestKit.kt` (il lettore finto conosce `dev.pampa.mail.debug.ai.attach`)
  - `core-assistant/src/test/kotlin/dev/pampa/pampai/core/assistant/assist/AssistExecutorTest.kt` (una asserzione, vedi § 4.3)

### `:app`
- **Creati:**
  - `app/src/main/kotlin/dev/pampa/pampai/assist/AndroidAssistConfirmationPresenter.kt`
  - `app/src/main/kotlin/dev/pampa/pampai/assist/AssistConfirmActivity.kt`
  - `app/src/main/kotlin/dev/pampa/pampai/assist/AssistConfirmActionReceiver.kt`
  - `app/src/main/kotlin/dev/pampa/pampai/di/AssistConfirmModule.kt`
  - `app/src/test/kotlin/dev/pampa/pampai/assist/AssistConfirmActivityTest.kt`
- **Modificati:**
  - `app/src/main/AndroidManifest.xml` (Activity e ricevitore, entrambi `android:exported="false"`)
  - `app/src/main/kotlin/dev/pampa/pampai/assist/AssistHostSource.kt` (`assistConfirmations()`, `AssistHostEntryPoint.confirmations()`)
  - `app/src/main/kotlin/dev/pampa/pampai/PampaiApplication.kt`
  - `app/src/test/kotlin/dev/pampa/pampai/assist/AssistTestApp.kt` (broker e presentatore finto)

### `:feature-assistant`
- **Creati:** `feature-assistant/src/test/kotlin/dev/pampa/pampai/feature/assistant/assist/AssistMailUiTest.kt`
- **Modificati:** `feature-assistant/src/main/kotlin/dev/pampa/pampai/feature/assistant/assist/FromAppsRoute.kt`

---

## 3. Scelte implementative

### 3.1 Tabella e catalogo (§ 2.A.2)
- `AssistToolTable.admits(rules, tool, allowConfirmedWrites = false)`: le letture come prima; uno strumento che non e' una
  lettura passa **solo** se `allowConfirmedWrites` e `isConfirmedCallerWrite(rules, tool)`:
  domanda fidata con `allowsActions` e `allowsConfirmations`, `tools != none`; catena degli involucri valida (≤ `MAX_DEPTH`,
  senza cicli); `RemoteTool` dell'app che chiede (autorita' **e** pacchetto dati dal sistema); non fonte protetta (C3);
  `needsConfirmation` su base, `info` e **ogni** involucro; nessun `longRunning`; lo strumento c'e' nel catalogo; gruppo
  presente con catena di padri senza cicli (`validGroupChain`, gruppo d'azione ammesso). Mai: scritture senza conferma,
  lavori lunghi, altre app, strumenti locali/memoria, niente in una domanda non fidata.
- **AI-52:** `isMailCaller(pkg)` (`dev.pampa.mail` + `.debug`/`.dev`): per Mail i `WebTools` non passano mai, neanche
  fidata con `tools = caller`.
- `AssistCatalog.registry(…, allowConfirmedWrites)` e `AssistToolGuard(…, allowConfirmedWrites)` usano lo stesso valore
  (doppio controllo invariato: catalogo e `prepareToolExecution`).

### 3.2 Ponte remoto (§ 2.A.1) — nota sulla scelta
- `prepareHost`: `assistCallerSet` (`AssistCallerReadBridgeCalls`, sola lettura) **solo** per
  `SourceBridgePolicy.protectedSource(catalog)` (ClasseViva, Fluidify): restano 100% sola lettura in `ASSIST`.
- Per le altre app (Pampa Mail, Fluid Weather) il set dell'assistenza riusa **la catena del set montato**:
  `ProvaWrites.guard(… SourceBridgeCalls(calls, gated) …)` con lo stesso catalogo offerto `ProvaWrites.offered`, cosi'
  `describe()` e `run(confirmed = true)` arrivano davvero all'app e PA-24 resta intatto. Sopra c'e' un sottile filtro
  `AssistCallerAppBridgeCalls`: le scritture confermate (non lunghe, `needsConfirmation` nel catalogo normalizzato **e**
  grezzo) passano; le letture restano su `AssistCallerReadBridgeCalls`.
- **Perche' il filtro:** `7ffb245` (residui Sol di .4a1) aveva esteso il set di sola lettura a tutte le app per la promessa
  3 («una lettura che torna un lavoro lungo inatteso si annulla e non si segue»), provata dal test esistente
  `AssistSourcesTest.ordinaryAppJobStoppedInCaller`. Riusare il set montato «nudo» avrebbe tolto quella difesa e rotto
  il test; il filtro la mantiene, senza toccare il test, e aggiunge solo le scritture confermate. `PreparedHost.assistCaller`
  quindi resta non nullo anche per le app ordinarie (con `assistAppSet` invece di `assistCallerSet`).

### 3.3 Broker delle conferme `ASSIST` (§ 2.B.1)
- `@Singleton AssistConfirmationBroker(presenter, timeoutMillis, fallbackDelayMillis)` + `@Inject constructor(presenter)`
  (60 000 ms / 400 ms di serie; configurabili nei test).
- `ask(sink, …)`: 1) `FluidUntrusted.current()` → `refused(Use.Confirmation, "conferma")` e `REJECTED` senza toccare
  superficie ne' sink; 2) `sink.duringConfirmation { … }` **fuori** dal `Mutex` (l'attesa in fila e' gia' una pausa
  dell'ospite, e `confirmationDone()` arriva sempre, anche annullata in fila); `null` → `REJECTED` senza mostrare niente;
  3) `Mutex` equo (FIFO); 4) id crescente + gettone `UUID.randomUUID()` una tantum; 5) ripiego dopo `fallbackDelayMillis`
  con **una sola transizione atomica** per richiesta (`PENDING → SHOWN` da `markShown`/`onShown`, `PENDING → FALLBACK`
  dal timer: mai tutte e due, nessuna race); 6) `withTimeoutOrNull(timeoutMillis)` → `CONFIRMED`/`REJECTED`/`TIMEOUT`;
  7) `finally` (anche su cancellazione): richiesta chiusa (`answer.cancel()`), `active` → `null`, `presenter.dismiss`.
- `current`/`markShown`/`resolve` valgono solo per la richiesta attiva ancora da decidere, con id **e** gettone
  (`MessageDigest.isEqual`); `resolve` consuma una volta sola; gettone sbagliato, id sbagliato, richiesta chiusa → no-op.
- SEC-35: `AssistPendingConfirmation.toString()` = `AssistPendingConfirmation(id=…)`; nessun log nel broker.

### 3.4 Superficie Android (§ 2.B.2)
- `AssistConfirmActivity` (non esportata, trasparente, `excludeFromRecents`, `noHistory`, `taskAffinity=""` per stare sopra
  l'app che chiede senza portare avanti il task di PampAI): legge solo `EXTRA_ID`/`EXTRA_TOKEN` (poi li toglie
  dall'intent), prende la richiesta da `broker.current`; se manca chiude subito. `onResume` → `markShown`. Dialogo con
  titolo `"<app>: conferma"`, messaggio `title` + `detail` (AI-51: azione, oggetto, destinatari), «Conferma» / «Annulla»,
  Indietro = no. Osserva `broker.active` (scope `Dispatchers.Main.immediate`, cancellato in `onDestroy`/chiusura): decisa
  dalla notifica, scaduta o annullata → si chiude da sola. Rotazione/Home non sono un «no».
- `AndroidAssistConfirmationPresenter`: `present` → `startActivity` (`NEW_TASK | NO_ANIMATION`, in `runCatching`);
  `showFallbackNotification` → canale `pampai_assist_confirm` `IMPORTANCE_HIGH`, `CATEGORY_MESSAGE`, `PRIORITY_HIGH`,
  `BigTextStyle`, `autoCancel`, `onlyAlertOnce`, versione pubblica senza testo della mail sullo schermo bloccato,
  `contentIntent` → Activity, azioni «Conferma»/«Annulla» → `PendingIntent.getBroadcast` espliciti con requestCode distinti,
  `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`; tutto in `runCatching` (permesso `POST_NOTIFICATIONS` mancante,
  `SecurityException`). `dismiss` → `NotificationManager.cancel(id)`.
- `AssistConfirmActionReceiver` (non esportato): `resolve(id, token, confirmed)`, e solo se riuscito cancella la notifica.
- Negli `Intent` e nei `PendingIntent` solo id, gettone (e scelta): provato dai test.
- Hilt: `AssistConfirmModule` fornisce `AssistConfirmationPresenter`; `PampaiApplication.assistConfirmations()` prende il
  broker dal grafo **pigramente** (`AssistHostEntryPoint.confirmations()`), senza nuovi campi iniettati (PA-22,
  `DataStartupWiringTest` invariato e verde).

### 3.5 Esecutore (§ 2.C)
- `allowConfirmedWrites = !call.untrusted && call.chat == null && call.origin == Foreground && call.rules.allowsConfirmations`,
  passato a catalogo, guardia, contesto (`actionsEnabled`, `confirmOverride`) e `AskInput.actionsEnabled`.
- `confirmOverride`: solo per uno strumento remoto **dell'app che chiede** (doppio controllo sul proprietario), etichetta
  dell'app data dal sistema (`call.caller.label`); mai `PampaiConfirmationGate`, mai `trustedActions`.
- `hasConfirmableTools = allowConfirmedWrites && registry.tools.any { it.needsConfirmation }`; `config(call, streamText,
  hasConfirmableTools)`: solo allora `totalBudgetMillis += CONFIRMATION_BUDGET_HEADROOM_MILLIS` (120 000) e
  `confirmationTimeoutMillis = AssistConfirmationBroker.DEFAULT_TIMEOUT_MILLIS`; `toolTimeoutMillis` e `finalReserveMillis`
  restano sul lavoro effettivo. Senza strumenti confermabili la configurazione e' identica al bit.
- **Ricevute:** `ConfirmedOperations` lega, per ogni operazione, il `Job` della coroutine dello strumento
  (`prepareToolExecution` e la conferma girano nella stessa coroutine dell'orchestratore) all'`operationId` e al titolo
  confermato (`ConcurrentHashMap`): due scritture confermate nello stesso giro tengono ognuna il proprio titolo (provato).
  `onToolOutput` emette `sink.receipt` solo se la domanda e' fidata, lo strumento non e' una lettura, la persona ha detto
  sì **per quell'operazione** e lo strumento non si e' fermato prima del ponte (`confirmation_not_granted`,
  `actions_disabled`). Esito: `COMPLETED`/`ACCEPTED` → `done`, `ERROR` → `failed`, `UNCERTAIN`/`null` → `uncertain`.
  Riga: `AiAssistRedaction.scrub(titolo confermato)` (ripiego `"<app>: <strumento>"`).
- **Prompt:** con scritture confermate il corpo dice che quelle dell'app partono solo dopo il sì (al posto di «che leggono
  e basta»); per Mail (AI-52) una regola breve: link solo come testo, nessun contenuto remoto, nessun destinatario preso da
  una mail in una bozza senza conferma esplicita.

### 3.6 «Dalle app» (§ 2.D)
- `FromAppsEntryCard`: `FluidStatusBadge("Non fidata", FluidTone.Warning, testTag "from-apps-untrusted-<requestId>")` sulle
  voci v3 con `untrusted == true` (come `FromAppsFileChatCard`); «Apri in `<app>`» resta nascosto per le non fidate.

---

## 4. Test

### 4.1 Nuovi test (tutti i nomi `< 50` caratteri; il piu' lungo 34)
- `:core-assistant` — `AssistMailAndConfirmationTest` (24): M-15 con istruzioni nascoste via ospite vero
  (`untrustedMailInjectionOnlyReads`), tabella Mail/`.debug` (`mailDebugAcceptedOnlyInDevBuild`), chat dei file di
  `dev.pampa.mail.debug` non fidata senza strumenti (`mailFileChatUntrustedToolsOff`), sì
  (`confirmedWriteYesRunsAndReceipts`, `hostWriteYesSavesReceipt` con `confirm waiting/done` e ricevuta salvata in
  `assist_history`), no, tempo scaduto col ripiego, annullamento in attesa, tetto delle attese finito, pausa del cane da
  guardia (domanda da 3 s, sì dopo 4 s: `confirmPausesHostWatchdog`), esclusioni (sottofondo, `tools = none`, non fidata,
  senza conferma, lunghe, altre app, web per Mail, azioni fidate, cancello della chat intatto), due scritture nello stesso
  giro, ricevute `uncertain`/`failed` redatte, broker (non fidata, gettoni, `markShown`, FIFO), SEC-35, C3/PA-24 sul ponte.
- `:app` — `AssistConfirmActivityTest` (7): sì/no dalla finestra, gettone mancante/sbagliato/riusato, risposta dalla
  notifica che chiude la finestra, ricevitore solo con `(id, token)` validi, ripiego su `pampai_assist_confirm` con
  «Conferma»/«Annulla» ed extra minimi poi rimosso da `dismiss`, componenti non esportati.
- `:feature-assistant` — `AssistMailUiTest` (1): badge «Non fidata» su voce v3 di Mail, niente «Apri in Pampa Mail», testo
  semplice; voce fidata con le tre ricevute (fatto, da verificare, non riuscito).

### 4.2 Esiti (XML freschi, `gradle-slots`, `--rerun`, `--max-workers=2`)

Lotto `pampai-4d-full-1`: `./gradlew --no-daemon --no-watch-fs :core-assistant:testDebugUnitTest --rerun
:feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun --max-workers=2 --continue` →
**BUILD SUCCESSFUL in 6m 17s** (`[gradle-slots] FINE … PASS, exit 0`, picco RAM 5251 MB). Le tre cartelle
`build/test-results/testDebugUnitTest` sono state cancellate prima; ogni XML ha `mtime >=` l'inizio del lotto (0 vecchi).

| Modulo | Suite XML | Test | Falliti | Errori | Saltati | Vecchi |
|---|---:|---:|---:|---:|---:|---:|
| `:core-assistant` | 119 | 923 | 0 | 0 | 0 | 0 |
| `:feature-assistant` | 37 | 187 | 0 | 0 | 0 | 0 |
| `:app` | 14 | 116 | 0 | 0 | 0 | 0 |
| **Totale** | **170** | **1226** | **0** | **0** | **0** | **0** |

1226 = 1194 esistenti + 32 nuovi (24 + 7 + 1). Un giro mirato precedente (`pampai-4d-targeted-1`) aveva 2 test nuovi
rossi per un difetto **dei test** (il modello finto chiamava uno strumento senza strumenti offerti: il recinto della spesa
incerta, C6, chiude la domanda con `failed`); corretti i copioni, nessun cambio al codice di produzione.

### 4.3 Un test esistente aggiornato
- `AssistExecutorTest.contextIsAssistSurface` diceva `assertFalse("nessuna azione in .4a1", ctx.actionsEnabled)`: e'
  proprio il contratto che il brief .4d (§ 2.C.3, `actionsEnabled = allowConfirmedWrites`) cambia. Ora controlla che una
  domanda fidata in primo piano senza chat abbia le azioni accese; che restino spente in sottofondo, con `tools = none` e
  in una domanda non fidata lo prova `AssistMailAndConfirmationTest.noConfirmedWritesOutsideForeground`.

---

## 5. Vincoli

- `engine/` non modificato: `git -C engine rev-parse HEAD` = `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`
  (`git submodule status engine` uguale); `engine.properties` invariato.
- Schemi Room `core-assistant/schemas/…/7..13.json` invariati (`git diff a245252 -- core-assistant/schemas` vuoto);
  nessuna migrazione, Room alla v13.
- `docs/piano-4.0/piano.md` invariato.
- Nessun nuovo componente esportato: `AssistConfirmActivity` e `AssistConfirmActionReceiver` con
  `android:exported="false"` (provato da `confirmComponentsNotExported`); nessun nuovo permesso.
- Isolamento .4a1: il sì delle domande delle app passa solo dal broker; `PampaiConfirmationGate` non vede niente e
  `trustedActions` non vale mai (`confirmedWriteYesRunsAndReceipts`, `trustedActionsNeverBypassBroker`).
- M-15: domanda non fidata → solo letture dell'app che chiede, zero conferme, zero ricevute, zero altre app/web/memoria.
- PA-24 intatto (`mailWritesFollowProvaWrites`); C3 intatto (`sourcesStayReadOnlyInAssistSets`).
- SEC-35: nessun log nuovo; `toString()` neutro; negli `Intent` solo id e gettone.
- Nomi `@Test` aggiunti: 32, tutti `< 50` caratteri (il piu' lungo 34: `noConfirmedWritesOutsideForeground`,
  `receiptsUncertainAndFailedRedacted`).
- `git diff --check` pulito. `local.properties` e segreti mai letti ne' toccati (nel worktree non c'e').

---

## 6. Note

- Il blocco BAL dell'avvio dell'Activity dallo sfondo e la notifica heads-up si verificano davvero solo su dispositivo
  (Robolectric non blocca `startActivity`): da confermare nel QA su Tab S9 con `dev.pampa.mail.debug`.
- Il ripiego della notifica non parte se la finestra si e' vista; se la persona poi la chiude con Home senza rispondere, la
  richiesta scade dopo 60 s (`TIMEOUT`, «nessuna conferma»), come previsto dal brief.
- Nessuna modifica all'engine necessaria.
