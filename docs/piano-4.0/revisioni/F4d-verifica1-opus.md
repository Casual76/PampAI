# F12.pampai.4d · Verifica giro 1 — critico indipendente #2 (Claude Opus 5.5, high)

- **Ramo:** `f12/4d-mail-non-fidate` · **base** `a2452529e367dcd8df05ef3a2d640b36d89f917d` · **HEAD verificato** `f00b0a275c4fe0834764d15f5a80b6caf5ad3afe`
- **Perimetro:** tutto il diff `a245252..f00b0a2` (24 file, +2473/−48), più il codice dell'engine R35 che il diff usa
  (`RemoteTool.run`, `AiOrchestrator.executeParallel`/`toolTimeoutMillis`, `AiAssistHost.awaitingConfirmation`/`confirmationDone`,
  `duringConfirmation`, `DelegatingAiTool`).
- **Gradle NV · dispositivo NV**: nessuna build e nessun test lanciati da me. La suite `--rerun` (1226/1226) del rapporto non l'ho
  rifatta. Il blocco BAL reale e la notifica heads-up si possono provare solo sul Tab S9.
- Solo lettura: l'unico file scritto è questo verbale. `local.properties` non letto.

---

## 0. Vincoli di integrità (controllati)

| Controllo | Esito |
|---|---|
| `git diff --check a245252..f00b0a2` | pulito (exit 0) |
| `engine/` (gitlink in base e in HEAD; `git -C engine rev-parse HEAD`) | `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` in tutti e tre |
| `engine.properties`, `docs/piano-4.0/piano.md` | invariati |
| Schemi Room (`*schemas*`, incluso `7..13.json`) | 0 file nel diff, Room resta alla v13 |
| Nuovi `@Test` | 32 (24 core + 7 app + 1 feature). Il nome più lungo ha 34 caratteri (`noConfirmedWritesOutsideForeground`, `receiptsUncertainAndFailedRedacted`), quindi tutti stanno sotto i 50 |
| Nuovi log (`Log.`, `println`, `Timber`, `printStackTrace`) in `src/main` | nessuno |
| Manifest | `AssistConfirmActivity` e `AssistConfirmActionReceiver` hanno `exported="false"`. Nessun nuovo permesso (`POST_NOTIFICATIONS` c'era già) |

---

## 1. Sicurezza M-15 / P-02 / `untrusted` / PA-24 / C3 / AI-52

### 1.1 Confini verificati (tutti fail-closed)

- **`AssistToolTable.admits` / `isConfirmedCallerWrite`** (`AssistToolTable.kt:94`). Una non-lettura passa solo se valgono
  tutte queste condizioni: `allowConfirmedWrites`, domanda non `untrusted`, `allowsActions`, `allowsConfirmations`,
  `tools != none`, catena di involucri valida, base `RemoteTool` dell'app che chiama (autorità **e** pacchetto dati dal
  sistema), fonte non protetta, `needsConfirmation` su base, `info` e su **ogni** involucro, nessun `longRunning`, strumento
  presente nel catalogo, gruppo con catena di padri senza cicli. Restano esclusi: le scritture senza conferma, i lavori lunghi,
  le scritture delle altre app, gli strumenti locali e la memoria.
- **`AssistCatalog.registry` e `AssistToolGuard`** ricevono lo stesso `allowConfirmedWrites`. Il doppio controllo (catalogo +
  `prepareToolExecution`) resta intatto.
- **`AssistExecutor`** (`AssistExecutor.kt:281`). `allowConfirmedWrites = !untrusted && chat == null && Foreground &&
  allowsConfirmations`. Quindi `Background`, `chat != null` (chat dei file e di testo) e `tools = none` non hanno scritture.
  Nelle domande non fidate: `confirmOverride = null`, `actionsEnabled = false`, nessuna scrittura nel catalogo,
  `onToolOutput` filtrato da `!call.untrusted`. In più l'engine ferma tutto da solo: `RemoteTool.run`/`describe` sotto
  `FluidUntrusted`, il filtro `untrusted` di `executeParallel` e `receipt()` con `untrustedStop` nell'ospite. Il muro M-15
  ha quindi tre livelli indipendenti.
- **`confirmOverride`** (`AssistExecutor.kt:315`). Fa un secondo controllo sul proprietario (`owners[tool].packageName ==
  caller`): qualunque altro strumento riceve `REJECTED`. L'etichetta viene dal sistema (`call.caller.label`).
- **`PampaiToolContext.confirmSafety`** (`PampaiToolContext.kt:138`). Con l'override il sì non passa mai da `gate.ask`, quindi
  né da `PampaiConfirmationGate` né da `trustedActions`: `trustedActions` si applica solo dentro `PampaiConfirmationGate.ask`
  (riga 29). Isolamento .4a1 confermato. Lo provano `trustedActionsNeverBypassBroker` e il controllo
  `kit.harness.gate.current == null` in `confirmedWriteYesRunsAndReceipts`.
- **AI-52**. `isMailCaller` (`dev.pampa.mail` più `.debug`/`.dev`) toglie i `WebTools` anche con `tools = caller`. Il ramo
  `else` di `admits` è l'unico da cui passano i `WebTools`, quindi la copertura è completa. È presente anche la regola
  `RULES_MAIL` nel prompt.
- **PA-24**. `ProvaWrites.guard` resta lo strato più esterno anche in `assistAppSet`, e `ProvaWrites.offered` toglie le
  scritture dal catalogo verso le app vere nella build di prova. Verso `.debug`/`.dev` le scritture passano. Lo prova
  `mailWritesFollowProvaWrites`, sia sul catalogo offerto sia sul ponte chiamato a mano.
- **C3**. `prepareHost` manda ClasseViva e Fluidify su `assistCallerSet` (sola lettura) se `protectedSource(catalog) ||
  protectedSource(gated)` è vero: fail-closed su entrambi i cataloghi. Lo prova `sourcesStayReadOnlyInAssistSets` su Release e
  su prova.

### 1.2 Deviazione `AssistCallerAppBridgeCalls` (`SourceBridgePolicy.kt:199`, `RemoteCatalogs.kt:161`)

Valutazione: **deviazione accettata, fail-closed, nessuna regressione trovata.**

- Letture (`confirmed = false`): passano da `AssistCallerReadBridgeCalls` come prima del diff. Stesso filtro sulle scritture
  (`knownWrite`, `ProvaWrites.writes` sui due cataloghi e sui gruppi d'azione), e un `Job` inatteso viene annullato. La
  promessa 3 e `AssistSourcesTest.ordinaryAppJobStoppedInCaller` restano valide. Rispetto a prima l'unica differenza è lo
  strato `SourceBridgeCalls` in mezzo. Ho verificato che per le fonti **non** protette `run`, `describe` e `status` passano
  dritti all'ospite, quindi il comportamento è identico.
- Scritture: `describe` e `run(confirmed = true)` passano solo con l'autorità del catalogo **e** `needsConfirmation && !longRunning`
  nel catalogo normalizzato **e** in quello grezzo. Tutto il resto riceve `ASSIST_READ_ONLY` o `SOURCE_AUTHORITY_MISMATCH`
  (lo prova `appBridgeRefusesOtherWrites`).
- `status` e `cancel` valgono solo per i `jobId` aperti da una scrittura confermata di questo stesso canale. Il canale ha la
  sua istanza di `SourceBridgeCalls`, separata da quella della chat.
- È un livello di difesa in più, non un buco. Il ponte da solo non guarda i gruppi d'azione né il proprietario, ma quelle
  regole le applicano tabella, guardia e `confirmOverride` prima di arrivare al ponte. Il ponte si raggiunge solo dagli
  strumenti di `assistSets` ammessi per nome dalla tabella.

---

## 2. Concorrenza, pausa del cane da guardia, timeout, ricevute

### 2.1 Broker (`AssistConfirmationBroker.kt`)

- `duringConfirmation` sta **fuori** dal `Mutex` (`:128`). Una conferma in fila è già una pausa dell'ospite, e
  `confirmationDone` arriva sempre (anche se la conferma viene annullata mentre è in fila: `withLock` si può cancellare, e
  il `finally` di `duringConfirmation` scatta comunque). Nell'ospite le attese annidate contano una sola volta
  (`s.confirming`), quindi due attese sovrapposte non consumano due volte `confirmMillis`. Corretto.
- `markShown` e il timer di ripiego fanno CAS sullo stesso `AtomicInteger`: solo una delle due transizioni da `PENDING` può
  riuscire. Il timer controlla anche `slot.get() === current`.
- **Non resta mai una notifica orfana.** `coroutineScope` aspetta la fine del figlio `fallback` anche dopo `fallback.cancel()`
  (la `cancel` è cooperativa e `showFallbackNotification` non sospende). Per questo `presenter.dismiss` nel `finally`
  esterno arriva sempre **dopo** un eventuale `notify`, anche quando la coroutine viene annullata da fuori.
- `resolve` consuma la risposta una volta sola (`CompletableDeferred.complete`). Nel `finally`, `answer.cancel()` fa sì che
  `matching` (con `isCompleted`) renda inutili un gettone tardivo, un id sbagliato o una richiesta già chiusa. Il confronto
  del gettone è a tempo costante (`MessageDigest.isEqual`).
- Prima di tutto il resto c'è il controllo `FluidUntrusted.current()`, che fa `refused(Use.Confirmation)` (lo prova
  `untrustedNeverAsksOrWaits`).

### 2.2 Timeout dell'orchestratore e dell'ospite

- Nessun `gate` è passato all'orchestratore, quindi `confirmationWindowMillis` vale `config.confirmationTimeoutMillis`
  (60 s). Un'operazione confermata ha come tetto `work + 60 s × confirmationsInRound`, limitato a `budgetRemaining −
  finalReserve`. Con il margine di 120 s sul budget, il tetto non taglia la finestra del sì nemmeno con una domanda da 3 s
  (lo prova `confirmPausesHostWatchdog`).
- **Due conferme nello stesso giro:** la seconda aspetta in fila al più 60 s e poi ha i suoi 60 s; l'orchestratore le
  concede `work + 120 s`. Sul lato ospite la pausa totale arriva al massimo a 120 s, cioè `confirmMillis`. Al limite il
  `confirmWatch` dell'ospite chiude la domanda con `timeout`: la cancellazione arriva al broker, che chiude finestra e
  notifica, e nessuna scrittura successiva parte. Fail-closed. Con 3-4 conferme nello stesso giro (`parallelTools = 4`) la
  domanda finisce in `timeout` dopo 120 s di attese. È accettabile e coerente con il tetto P-02.
- `awaitsConfirmation` arriva al `RemoteTool` attraverso `TracedTool` (`DelegatingAiTool … by wrapped`): verificato.

### 2.3 Ricevute (`receiptOf`, `ConfirmedOperations`, `AssistExecutor.kt:1128/1161`)

- La correlazione per `Job` è corretta. Nell'orchestratore, `prepareToolExecution` e `tool.run` girano nello **stesso**
  blocco `withTimeoutOrNull`, e nella catena `TracedTool → RemoteTool → host.confirm → ctx.confirm → confirmSafety →
  override` non c'è nessun `withContext`. Con due chiamate in parallelo ognuna ha il proprio `async`, quindi un `Job` diverso
  e un titolo diverso (lo prova `twoWritesSameTurnKeepTitles`, con esiti `done` e `failed` distinti).
- Casi verificati:
  - errore prima del ponte (guardia, argomenti, `actions_off`): nessun titolo o un codice escluso, quindi nessuna ricevuta;
  - no, `TIMEOUT`, `confirmation_not_granted`: nessuna ricevuta;
  - timeout dell'orchestratore **dopo** il sì, mentre il ponte lavora: ricevuta `uncertain`. È la semantica giusta;
  - `RemoteResult.Error`: `UNCERTAIN`, quindi «da verificare»;
  - `ToolOutcome.ERROR`: «non riuscito».
- La riga della ricevuta è passata da `AiAssistRedaction.scrub`, che l'ospite applica una seconda volta (lo prova
  `receiptsUncertainAndFailedRedacted`). In una domanda `untrusted` le ricevute sono zero, per tre motivi indipendenti.

---

## 3. Android: UI, ciclo di vita, BAL

- **Componenti non esportati.** Activity trasparente, `excludeFromRecents`, `noHistory`, `taskAffinity=""`. Il ricevitore è
  raggiungibile solo dai `PendingIntent` immutabili ed espliciti di PampAI. Lo prova `confirmComponentsNotExported`.
- **SEC-35.** Negli `Intent` e nei `PendingIntent` ci sono solo id e gettone (più la scelta, per il ricevitore). I test
  controllano l'insieme esatto delle chiavi negli extra. La notifica ha `VISIBILITY_PRIVATE`, una versione pubblica senza
  testo e un canale con `lockscreenVisibility` privata. `toString()` di `AssistPendingConfirmation` e di `Slot` è neutro.
- **`PendingIntent` distinti.** `requestCode = id × 3 + slot`, senza overflow per `id ≤ 2^28`. Flag `FLAG_IMMUTABLE |
  FLAG_UPDATE_CURRENT`.
- **Errori.** `notify`, `startActivity`, `cancel` e `getSystemService` stanno tutti in `runCatching`, quindi un
  `SecurityException` o un permesso mancante non fanno cadere l'app.
- **Chiusura reattiva.** L'Activity osserva `broker.active` su `Main.immediate`. Se la richiesta viene decisa dalla notifica,
  scade o viene annullata dal chiamante, il dialogo si chiude e l'Activity fa `finish` (lo prova
  `notificationAnswerClosesWindow`). Con un gettone mancante, sbagliato o già usato l'Activity chiude subito senza mostrare
  nulla.
- **Rotazione.** Ho analizzato il codice senza eseguirlo. `setIntent(Intent(action))` cambia solo `mIntent` dell'istanza. Alla
  ricreazione Android riusa l'intent originale del record, che contiene ancora id e gettone. La richiesta è ancora attiva
  (in `onDestroy` il cancel listener viene tolto prima del `dismiss`), quindi il dialogo ricompare e la rotazione non vale come
  «no». Comportamento corretto, ma senza test (vedi N-5).
- **`FromAppsRoute`.** Il badge «Non fidata» compare sulle voci v3 con `untrusted == true`, con il testTag richiesto, e
  «Apri in» resta nascosto. Lo prova `mailUntrustedBadgeAndReceipts`, che conta esattamente un badge e verifica le tre
  ricevute con i loro esiti.

---

## 4. Qualità delle prove

- I 32 nuovi test controllano davvero i confini. Le prove dell'ospite passano dal vero `ContentProvider` dell'engine, con il
  vero `prepareHost` e il vero esecutore. Ogni test controlla gli effetti sul ponte (`runs`, `described`, `confirmed`), gli
  eventi sul filo (`confirm waiting/done`, `receipt`) e quello che viene salvato (`untrusted`, `receiptsJson`). Non ho
  trovato test vacui.
- La modifica a `AssistExecutorTest.contextIsAssistSurface` (`assertFalse` → `assertTrue` su `actionsEnabled`) è giustificata:
  il contratto .4d cambia proprio questo. I casi negativi (sottofondo, `none`, non fidata) sono coperti da
  `noConfirmedWritesOutsideForeground`.
- **Lacune (non bloccanti):**
  - nessun test sui numeri di `config()`: identici al bit senza strumenti confermabili, `+120 s` e `60 s` con strumenti
    confermabili;
  - nessun test su ricreazione e rotazione, sul tasto Indietro e sul tocco fuori dal dialogo dell'Activity;
  - in `onlyConfirmedCallerWritesAdmitted` la guardia viene costruita sul registry della chat, non su quello della domanda.
    Prova la tabella ma non la coppia catalogo/guardia della stessa domanda.

---

## 5. Rilievi

### Bloccanti

**Nessuno.**

### Non bloccanti

**N-1 (medio, da correggere prima della stable).** Il margine `+120 s` sul `totalBudgetMillis` (`AssistExecutor.kt:1115`)
si applica **sempre** quando il catalogo contiene una scrittura confermabile. Succede quindi in ogni domanda fidata in primo
piano di Mail, anche se la domanda chiede solo di leggere o riassumere.
- Nell'orchestratore il budget decide:
  - `forceFinal` (`AiOrchestrator.kt:710`);
  - `readTimeoutFor(…, budget.remainingMillis)` (`:726`, `:1727`);
  - le decisioni di failover e retry (`:1585`, `:1757`, `:1817`);
  - il tetto delle letture (`budgetRemaining − 5 s`).
- Con 120 s in più l'orchestratore non chiude più la risposta con la riserva finale prima della scadenza vera
  (`call.timeoutMillis`, che resta compito del cane da guardia dell'ospite). Una domanda lenta finisce con `timeout`
  dell'ospite invece di dare una risposta finale ordinata.
- Il brief (§ 2.C.3) prescriveva proprio questo, quindi non è un difetto dell'implementazione. È però un peggioramento reale
  dell'affidabilità per le domande di Mail.
- Correzione proposta: un orologio che si ferma durante le pause. L'esecutore avvolge il `sink` contando le pause di
  `duringConfirmation`, passa ad `AiOrchestrator` `clock = { clock() − pausedMillis }` e toglie il margine. In alternativa,
  almeno un controllo QA su una domanda Mail lenta (timeout breve e fornitore lento) per misurare l'effetto.

**N-2 (basso).** Il broker è un `@Singleton` con una fila unica per tutte le app. Esempio: l'app B è in fila dietro una
conferma di A che dura fino a 60 s. Sull'orchestratore di B, quel tempo in fila non è coperto da `work + 60 s × n` (dove `n`
conta solo le conferme del giro di B). L'orchestratore può quindi chiudere lo strumento di B mentre la sua finestra è ancora
aperta: la cancellazione chiude la finestra e lo strumento finisce come `UNCERTAIN "timeout"`, senza ricevuta né scrittura.
Inoltre il tempo in fila consuma il tetto `confirmMillis` di B. Il comportamento è fail-closed ma confonde chi usa l'app.
Proposta: documentarlo, oppure far partire `withTimeoutOrNull` solo dopo aver preso il lock (già così) e rifiutare subito
(`REJECTED` con una frase per il modello) se la fila è occupata da un'altra app.

**N-3 (basso, UX).** Due casi del dialogo.
- *Home.* Con `noHistory` l'Activity finisce, lo stato è già `SHOWN` e quindi la notifica di ripiego non parte. La persona
  non ha più modo di rispondere fino alla scadenza dei 60 s (il rapporto lo ammette al § 6).
- *Tocco fuori dal dialogo.* Un `AlertDialog` cancellabile di solito si chiude anche toccando fuori, e qui il tocco fuori
  vale come «no». Sopra l'app chiamante questo è facile da fare per sbaglio, e contraddice in parte «chiudere senza rispondere
  non è un no».
- Proposta: `setCanceledOnTouchOutside(false)`. In `onUserLeaveHint`/`onStop`, se la richiesta è ancora attiva, postare la
  notifica di ripiego (con un metodo del broker apposito, ad esempio `reopen(id, token)`).

**N-4 (basso, da QA).** Sono probabili due condizioni insieme.
- Da Android 14, l'avvio dell'Activity da un servizio legato a un'app in primo piano è di norma bloccato (BAL), quindi la
  notifica di ripiego diventa la strada principale.
- Su Android 13+ senza `POST_NOTIFICATIONS` concesso, il ripiego viene scartato in silenzio.

Insieme danno 60 s di attesa con nulla a schermo. Va provato sul Tab S9 con il permesso negato. Proposta: se
`areNotificationsEnabled()` è falso e la finestra non compare entro il ripiego, chiudere subito con `REJECTED` e un testo che
il modello possa riferire («attiva le notifiche di PampAI per confermare»).

**N-5 (nit).** Il commento accanto a `setIntent(Intent(intent?.action))` (`AssistConfirmActivity.kt:42`) dice che il gettone
«non resta in giro». In realtà resta nell'intent del record di sistema, ed è proprio questo che fa funzionare la rotazione.
Mancano test Robolectric per `controller.recreate()`, Indietro (`onBackPressed` → `REJECTED`) e il tocco fuori.

**N-6 (nit, difesa in profondità).** Il pulsante «Conferma» non ha `filterTouchesWhenObscured`. Proposta:
`dialog.getButton(BUTTON_POSITIVE).filterTouchesWhenObscured = true` dopo `show()`, contro il tapjacking da sovrapposizione.

**N-7 (nit, difesa in profondità).** Quando `allowConfirmedWrites` è falso, `confirmOverride` è `null` e `confirmSafety`
nella superficie ASSIST ricadrebbe su `PampaiConfirmationGate`. Oggi è irraggiungibile, perché nessuno strumento ammesso
chiama `confirmSafety` (`ricorda` è escluso) e il comportamento era già così prima del diff. Proposta: in ASSIST passare
sempre un override, che risponde `REJECTED` quando le scritture non sono ammesse. Così l'isolamento .4a1 diventa strutturale.

**N-8 (nit).**
- Corsa al confine del timeout: `resolve(true)` può restituire `true` (finestra e notifica si chiudono come se fosse
  confermato) proprio mentre `withTimeoutOrNull` è già scaduto (`TIMEOUT`). È fail-closed: nessuna scrittura parte.
- `MAIL_DEV_SUFFIXES` duplica `AiAssistPolicy.DEV_SUFFIXES` dell'engine.
- `import kotlinx.coroutines.Job` è finito in mezzo agli import `dev.antigravity` (`AssistExecutor.kt`). Solo estetica.

---

## 6. Verdetto

Nel giro 1 non ho trovato difetti bloccanti. Il muro M-15 ha tre livelli indipendenti. Le scritture confermate di P-02 sono
limitate all'app chiamante, con conferma esplicita e isolate da `PampaiConfirmationGate` e `trustedActions`. PA-24, C3 e
AI-52 sono intatti. La deviazione `AssistCallerAppBridgeCalls` è fail-closed e non causa regressioni. Broker, ricevute e
superficie Android sono corretti anche nei casi di concorrenza che ho analizzato. Raccomando di chiudere N-1 (budget e
orologio fermo durante le pause) e di provare N-3 e N-4 nel QA sul Tab S9 prima del rilascio stable.

**SI UNISCE**

*(Gradle NV · dispositivo NV)*
