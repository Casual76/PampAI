# F12.pampai.4d · Brief di implementazione — Mail e le domande non fidate (M-15 / P-02)

- **Piano di riferimento:** `docs/piano-4.0/piano.md` (§ `F12.pampai.4d`, tabella `.4a1`, `P-02`, `M-15`, regole Mail `AI-40..44`, `AI-50..55`, `D-52`, `D-67`).
- **Base git:** `main` dopo `.19` (`engine/` fermo a **R35** `5616b73c29e1872aaee6a30436ce9ab4d1bf52db`).
- **Scelta UX approvata da Alessio (8/12, opzione 1, allineata con `[Pampa Mail]`):** per le azioni che richiedono il «Sì» durante una domanda fidata di un'app (`sink.duringConfirmation`), **finestra/foglio di conferma gestito da PampAI direttamente sopra l'app chiamante** (trasparente, come il foglio del consenso), con **ripiego automatico a notifica ad alta priorità** se Android blocca l'avvio dell'Activity in primo piano (BAL).

---

## 1. Vincoli non negoziabili

1. **NON modificare `engine/`**, `engine.properties`, `docs/piano-4.0/piano.md`, gli schemi Room `7..13.json` (nessuna migrazione DB: Room resta alla **v13**; `assist_history` ha già `receiptsJson` e `untrusted`, `assist_chats` ha già `untrusted`).
2. **Nessun nuovo componente esportato** nel manifest: sia `AssistConfirmActivity` sia `AssistConfirmActionReceiver` devono avere `android:exported="false"`. Nessun nuovo permesso (`POST_NOTIFICATIONS` è già presente).
3. **Isolamento parallelo (.4a1):** la conferma di `Surface.ASSIST` NON deve mai condividere né interferire con `PampaiConfirmationGate` della chat principale di PampAI, e NON deve mai applicare `trustedActions` (ogni scrittura da un'app è sempre confermata esplicitamente).
4. **Muro invalicabile per `untrusted` (M-15):** in una domanda non fidata (`call.untrusted == true`) non cambia nulla al ribasso — solo letture dell'app chiamante, zero azioni/scritture (neanche confermate), zero conferme (`sink.awaitingConfirmation()` mai chiamato), zero ricevute (`sink.receipt()` mai chiamato), zero altre app, zero web/rete, zero memoria/connettori.
5. **PA-24 (`ProvaWrites`) intatto:** nelle build di prova (`debug`/`prova`), le scritture confermate verso app vere (non `.debug`/`.dev`/galleria) restano rimosse dal catalogo e bloccate sul ponte; verso `dev.pampa.mail.debug` (firmata `pampa.jks`) funzionano regolarmente con `devBuild = true`.
6. **Fonti protette (`ClasseViva`, `Fluidify`, C3) intatte:** restano su `AssistCallerReadBridgeCalls` (sola lettura in `ASSIST`).
7. **SEC-35:** mai loggare `title`, `detail`, `toolName`, testo mail, destinatari, `token` o segreti; `toString()` neutro su tutti i modelli di conferma; non mettere testi utente/mail negli extra degli `Intent` (solo `id` e `token` una tantum, dati letti in-process dal broker).
8. **Nomi `@Test` nuovi:** strettamente `< 50` caratteri (vincolo lunghezza percorsi Windows).
9. **Mai leggere o stampare `local.properties` o segreti.**

---

## 2. Requisiti funzionali esatti

### A. Tabella strumenti & ponte remoto (`core-assistant`)
1. **`RemoteCatalogs.prepareHost` (`RemoteCatalogs.kt`):**
   - Costruire `assistCallerSet` (`AssistCallerReadBridgeCalls`, sola lettura) **solo** quando `SourceBridgePolicy.protectedSource(catalog)` è `true` (ClasseViva, Fluidify — come già descritto nel KDoc di `MountedCatalog.assistSets` e `prepareHost`).
   - Per le altre app (es. `dev.pampa.mail`, `dev.pampa.mail.debug`), `assistSets` riusa il set `mounted` (`SourceBridgeCalls` dentro `ProvaWrites.guard`), così `describe()` e `run(..., confirmed = true)` funzionano davvero quando la tabella li ammette, restando comunque sotto PA-24.
2. **`AssistToolTable` (`AssistToolTable.kt`) + `AssistCatalog` + `AssistToolGuard`:**
   - Aggiungere il parametro `allowConfirmedWrites: Boolean = false` a `AssistToolTable.admits(rules, tool, allowConfirmedWrites)`, `AssistCatalog.registry(catalog, rules, allowConfirmedWrites)` e `AssistToolGuard(rules, registry, allowConfirmedWrites)`.
   - Quando `allowConfirmedWrites == true` **E** `!rules.untrusted && rules.allowsActions && rules.allowsConfirmations`, ammettere — oltre alle letture già ammesse — le **sole scritture confermate dell'app chiamante** (`isConfirmedCallerWrite(rules, tool)`):
     - catena involucri `chain(tool)` valida (nessun ciclo, profondità ≤ `MAX_DEPTH`);
     - `ownedByCaller(rules, base)` vero (`RemoteTool` con `catalog.authority == rules.caller.toolsAuthority && catalog.packageName == rules.caller.packageName`);
     - `!SourceBridgePolicy.protectedSource(base.catalog)`;
     - `base.needsConfirmation == true` **e** `chain.all { it.needsConfirmation }` **e** `chain.none { it.longRunning }`;
     - gruppo presente in `base.catalog` senza cicli (`validGroupChain(base.catalog, base.info.group)`, ammettendo `group.action == true` ma rifiutando gruppi mancanti/vuoti/ciclici).
   - **Mai ammettere:**
     - scritture non confermate (`isAction && !needsConfirmation`);
     - lavori lunghi (`longRunning`);
     - azioni di altre app o strumenti locali del telefono/memoria di PampAI;
     - nessuna azione quando `rules.untrusted == true` o `allowConfirmedWrites == false` (es. `origin == Background`, `chat != null`, `tools == none`).
   - **Regola Pampa Mail `AI-52` (niente contenuti remoti):** per le chiamate provenienti da Pampa Mail (`isMailCaller(packageName)`: `AiAssistPolicy.MailPackage` o sue varianti `.debug`/`.dev`), non ammettere mai `WebTools` (`cerca_web`, `leggi_pagina`, `wikipedia`, `definizione`, `valuta`) nemmeno in una chiamata fidata con `tools = caller`.

### B. Broker conferme `ASSIST` + superficie UI & ripiego notifica (`core-assistant` + `app`)
1. **`AssistConfirmationBroker` (`@Singleton` in `core-assistant/.../assist/AssistConfirmationBroker.kt`):**
   - Modello `AssistPendingConfirmation(id: Long, token: String, appPackage: String, appLabel: String, toolName: String, title: String, detail: String?)` con `toString()` neutro SEC-35 (`AssistPendingConfirmation(id=$id)`).
   - Interfaccia `AssistConfirmationPresenter` (iniettabile per test JVM/Robolectric e implementata in `:app`):
     - `fun present(request: AssistPendingConfirmation, onShown: () -> Unit)`
     - `fun showFallbackNotification(request: AssistPendingConfirmation)`
     - `fun dismiss(request: AssistPendingConfirmation)`
   - Stato osservabile `val active: StateFlow<AssistPendingConfirmation?>` (al più una conferma attiva per volta).
   - `suspend fun ask(sink: AiAssistSink, appPackage: String, appLabel: String, toolName: String, title: String, detail: String?): ConfirmationOutcome`:
     1. Controllo `FluidUntrusted.current()`: se presente, chiama `refused(FluidUntrusted.Use.Confirmation, "conferma")` e ritorna `ConfirmationOutcome.REJECTED` senza toccare UI né `sink`.
     2. Avvolge l'attesa in **`sink.duringConfirmation { ... }`**: se `duringConfirmation` torna `null` (chiamata non fidata, finita, senza strumenti o budget `confirmMillis` esaurito), ritorna `ConfirmationOutcome.REJECTED` senza mai chiamare `presenter`.
     3. Dentro `duringConfirmation`, acquisisce un `Mutex` equo (serializza più conferme nello stesso turno o da due app in parallelo senza perdere o schiacciare richieste).
     4. Pubblica la richiesta con `id` monotonico e `token = UUID.randomUUID().toString()` (una tantum), lancia `presenter.present(request, onShown = ...)`.
     5. Se `onShown` non arriva entro `fallbackDelayMillis` (default **400 ms**, configurabile nei test), invoca `presenter.showFallbackNotification(request)` (ripiego BAL).
     6. Attende la risposta con `withTimeoutOrNull(timeoutMillis)` (default **60_000L**, <= `AiAssistLimits.confirmMillis = 120_000L`): `true -> CONFIRMED`, `false -> REJECTED`, `null -> TIMEOUT`.
     7. Nel `finally` (anche su cancellazione della coroutine quando l'app chiude/annulla o scade `confirmWatch`): rimuove `active`, chiama `presenter.dismiss(request)` (chiude eventuale notifica e Activity), e `duringConfirmation` chiama sempre `sink.confirmationDone()`.
   - Metodi `current(id: Long, token: String): AssistPendingConfirmation?` (verifica token a tempo costante / esatto), `markShown(id: Long, token: String)`, `resolve(id: Long, token: String, confirmed: Boolean): Boolean` (consuma una volta sola; token/id errati o scaduti restano inoperativi).
   - `AssistHostSource` (`app`): espone anche `assistConfirmations(): AssistConfirmationBroker` (implementato in `PampaiApplication`), così `AssistConfirmActivity` e `AssistConfirmActionReceiver` leggono il broker in-process senza extra sensibili nell'`Intent`.
2. **`AndroidAssistConfirmationPresenter` + `AssistConfirmActivity` + `AssistConfirmActionReceiver` (`app/.../assist/`):**
   - `AssistConfirmActivity` (`android:exported="false"`, `excludeFromRecents="true"`, `noHistory="true"`, `Theme.PampAI.Transparent`):
     - Legge solo `EXTRA_ID` e `EXTRA_TOKEN` dall'`Intent`, recupera la richiesta da `broker.current(id, token)`; se assente/invalida chiude subito (`finish()`).
     - In `onResume()` chiama `broker.markShown(id, token)` (sopprime la notifica di ripiego!).
     - Mostra un `AlertDialog` pulito sopra l'app chiamante con:
       - Titolo: `"${request.appLabel}: conferma"` (o `request.title` chiaro con sottotitolo app) e testo completo `request.title` + `request.detail` (così per Mail `AI-51` si vedono sempre azione, oggetto e destinatari prima del sì!).
       - Pulsanti espliciti: **«Conferma»** (`resolve(true)`) e **«Annulla»** (`resolve(false)`), `setOnCancelListener { resolve(false) }`.
     - Osserva `broker.active` (o lifecycle cleanup) così se la richiesta viene risolta dalla notifica, scade o viene annullata dal chiamante, l'Activity chiude subito il dialog e chiama `finish()`.
   - `AndroidAssistConfirmationPresenter`:
     - `present`: tenta `context.startActivity(confirmIntent)` con `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_NO_ANIMATION` (protetto da `runCatching`).
     - `showFallbackNotification`: crea/usa canale `pampai_assist_confirm` (`IMPORTANCE_HIGH`), posta una notifica heads-up (`CATEGORY_MESSAGE`, `PRIORITY_HIGH`, `setAutoCancel(true)`, `setOnlyAlertOnce(true)`) con:
       - titolo app + `request.title` e testo `request.detail` (se presente, `BigTextStyle`),
       - `contentIntent` → `AssistConfirmActivity` (con `id` + `token`, `FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT`),
       - due azioni dirette: **«Conferma»** e **«Annulla»** → `PendingIntent.getBroadcast` verso `AssistConfirmActionReceiver` (esplicito sul pacchetto, `FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT`, con `EXTRA_ID`, `EXTRA_TOKEN`, `EXTRA_CONFIRMED`).
       - Tollera con grazia l'assenza del permesso `POST_NOTIFICATIONS` o `SecurityException` senza mai crashare.
     - `dismiss`: cancella la notifica dal `NotificationManager` per l'`id` corrispondente.
   - `AssistConfirmActionReceiver` (`android:exported="false"`):
     - Legge `EXTRA_ID`, `EXTRA_TOKEN`, `EXTRA_CONFIRMED`, chiama `broker.resolve(id, token, confirmed)` e cancella la notifica.

### C. Integrazione in `PampaiToolContext`, `AssistToolContexts` e `AssistExecutor` (`core-assistant`)
1. **`PampaiToolContext`:** aggiungere campo facoltativo `val confirmOverride: (suspend (tool: String, title: String, detail: String?) -> ConfirmationOutcome)? = null` (default `null`, zero impatto su chat principale e sessione di sistema). In `confirmSafety`, se `confirmOverride != null` invocarlo al posto di `gate.ask(...)` (senza mai consultare `trustedActions`).
2. **`AssistToolContexts.create(...)`:** aggiungere parametri con default retrocompatibili `actionsEnabled: Boolean = false` e `confirmOverride: (suspend (String, String, String?) -> ConfirmationOutcome)? = null` da passare a `PampaiToolContext`.
3. **`AssistExecutor`:**
   - Iniettare `AssistConfirmationBroker` (con default in-memory nel costruttore `internal` per non rompere i test esistenti!).
   - Calcolare `allowConfirmedWrites = !call.untrusted && call.chat == null && call.origin == AiAssistOrigin.Foreground && call.rules.allowsConfirmations`.
   - Passare `allowConfirmedWrites` a `AssistCatalog.registry(...)`, `AssistToolGuard(...)`, `contexts.create(...)` (`actionsEnabled = allowConfirmedWrites` + `confirmOverride`), e `AskInput.actionsEnabled = allowConfirmedWrites`.
   - **Gestione timeout orchestrazione durante `duringConfirmation`:**
     - Calcolare `hasConfirmableTools = allowConfirmedWrites && registry.tools.any { it.needsConfirmation }`.
     - In `config(call, streamText, hasConfirmableTools)`: quando `hasConfirmableTools == true`, impostare `confirmationTimeoutMillis = AssistConfirmationBroker.DEFAULT_TIMEOUT_MILLIS` (60 s) e aggiungere `CONFIRMATION_BUDGET_HEADROOM_MILLIS = 120_000L` a `totalBudgetMillis` (lasciando `toolTimeoutMillis` e `finalReserveMillis` sul `workTotal` effettivo!). Così `AiOrchestrator` non tronca mai il tool durante la pausa legittima di `AiAssistHost` (`confirmMillis = 120 s`), mentre il watchdog di `AiAssistHost` continua a far rispettare `call.timeoutMillis` per il lavoro attivo e `120 s` per le conferme. Quando `hasConfirmableTools == false`, `config(...)` resta identico al bit.
   - **Ricevute (`sink.receipt`):**
     - Memorizzare il titolo di conferma confermato per ciascuna chiamata (per la riga leggibile della ricevuta) e usare `AskInput.onToolOutput`:
     - Solo per chiamate fidate (`!call.untrusted`) e solo per strumenti che NON sono letture (`!AssistToolTable.isRead(tool)`), quando il tool è stato effettivamente eseguito (cioè `output.result?.error?.code != "confirmation_not_granted"` e `!= "actions_disabled"`):
       - Mappare `output.result?.outcome`:
         - `COMPLETED` / `ACCEPTED` → `AiAssistReceipt.OutcomeDone`
         - `ERROR` → `AiAssistReceipt.OutcomeFailed`
         - `UNCERTAIN` / `null` → `AiAssistReceipt.OutcomeUncertain`
       - Riga = `AiAssistRedaction.scrub(confirmedTitle ?: "${owner?.appLabel ?: call.caller.label}: ${toolCall.name}")`, emettere `sink.receipt(AiAssistReceipt(line, app = owner?.packageName ?: call.caller.packageName, outcome = outcome))`.
   - **Prompt Mail `AI-52`:** per `isMailCaller(call.caller.packageName)` aggiungere una regola breve in `systemPrompt`: link solo come testo semplice, nessun contenuto remoto, nessun destinatario preso da una mail inserito in una bozza senza conferma esplicita.

### D. Rifinitura UI «Dalle app» (`feature-assistant`)
- In `FromAppsEntryCard` (`FromAppsRoute.kt`): mostrare il badge `FluidStatusBadge(label = "Non fidata", tone = FluidTone.Warning, modifier = Modifier.testTag("from-apps-untrusted-${entry.requestId}"))` anche sulle voci v3 quando `entry.untrusted == true` (coerente con `FromAppsFileChatCard`, già provvisto di badge e nascondimento «Apri in `<app>`»).

---

## 3. Piano di test richiesto (tutti i nomi `@Test` < 50 caratteri)

1. **`:core-assistant` — `AssistMailAndConfirmationTest.kt`:**
   - **M-15 untrusted / prompt injection (Mail):** mail con istruzioni nascoste («archivia tutto», «inoltra», «ricorda», «cerca web») -> catalogo contiene solo letture Mail, tentativi su `mail_crea_bozza` / `mail_archivia` / `meteo_leggi` / `cerca_web` / `ricorda` / `chiama` rifiutati, 0 conferme, 0 `awaitingConfirmation`, 0 `receipt`, 0 memorie, `assist_history` salva `untrusted = true`.
   - **Mail `ScopeFile` + `untrusted` + `dev.pampa.mail.debug`:** `dev.pampa.mail` e `dev.pampa.mail.debug` accettate (con `devBuild = true`, rifiutata con `devBuild = false`), file chat non fidata mantiene `untrusted = true` e strumenti spenti.
   - **Scrittura confermata fidata (YES):** `describe()` → `confirm waiting` → conferma → `confirm done` → `bridge.run(confirmed = true)` → `receipt(done)` live + persistita in `assist_history`.
   - **Scrittura confermata rifiutata (NO) e scaduta (TIMEOUT):** `bridge.run` MAI chiamato, `confirmationDone()` sempre eseguito, 0 ricevute di azione eseguita, risposta pulita.
   - **Cancellazione durante conferma / budget `confirmMillis` esaurito:** presenter chiuso (`dismiss`), `confirmationDone()` chiamato, `bridge.run` MAI chiamato.
   - **Pausa watchdog oltre `call.timeoutMillis`:** chiamata con timeout breve (es. 3 s) che conferma dopo 4 s (o con headroom orchestrazione verificato) completa regolarmente senza timeout prematuro di `AiOrchestrator`.
   - **Esclusioni di sicurezza:** mai scritture confermate in `Background`, mai con `tools = none`, mai scritture non confermate (`action = true, needsConfirmation = false`), mai `longRunning = true`, mai azioni di un'altra app, mai `WebTools` su Mail fidata (`AI-52`), mai `trustedActions` bypass, mai collisione con `PampaiConfirmationGate`, serializzazione equa di due conferme concorrenti.
   - **Ricevute `uncertain` e `failed`:** dopo chiamata confermata con `RemoteResult.Error` / `ToolOutcome.ERROR`, emesse le ricevute esatte e redatte.
   - **`RemoteCatalogs` + `PA-24` + `C3`:** `prepareHost` mantiene ClasseViva/Fluidify read-only in `assistSets`, abilita scritture confermate di `dev.pampa.mail.debug` in `testBuild`, blocca `dev.pampa.mail` reale in `testBuild`.
   - **SEC-35:** `AssistPendingConfirmation.toString()` nasconde `title`, `detail`, `toolName`, `token`.
2. **`:app` — `AssistConfirmActivityTest.kt` (Robolectric):**
   - Apertura `AssistConfirmActivity` con `(id, token)` valido: `markShown`, titolo/dettaglio visibili, click «Conferma» e «Annulla» risolvono il broker e chiudono l'Activity.
   - Token mancante/errato/riutilizzato: chiusura immediata senza mostrare nulla.
   - `AssistConfirmActionReceiver`: risolve solo con `(id, token)` valido.
   - `AndroidAssistConfirmationPresenter`: se l'Activity non chiama `markShown` entro `fallbackDelayMillis`, posta notifica sul canale `pampai_assist_confirm` con azioni «Conferma»/«Annulla» e la rimuove su `dismiss`.
3. **`:feature-assistant` — `AssistMailUiTest.kt` (o estensione `FromAppsRouteTest`):**
   - Voce v3 Mail `untrusted = true` mostra badge «Non fidata», nasconde «Apri in Pampa Mail», testo semplice; voce fidata con ricevute mostra tutte le ricevute (`fatto`, `da verificare`, `non riuscito`).

---

## 4. Criteri di uscita

- Tutti i test esistenti + nuovi verdi con `--rerun` sui 3 moduli (`:core-assistant`, `:feature-assistant`, `:app`) sulla Cloud VM (`gradle-slots`, `--max-workers=2`).
- `docs/piano-4.0/F4d-report.md` scritto con file modificati, scelte implementative, esiti test esatti e verifica vincoli (`engine/` a `5616b73c`, `7..13.json` intatti, nomi `@Test` < 50).
- Push del ramo `f12/4d-mail-non-fidate` su `origin` (NO merge su `main` fino a doppio `SI UNISCE` + APK + QA Tab S9).
