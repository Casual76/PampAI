# F12.pampai.4a2 · Critica indipendente 2 (Claude Opus 5.5, `high`)

- **Ramo:** `f12/4a2-consenso-dalle-app`, HEAD `5bb95dd` (ultimo commit di codice `bbb9b15`), base `main` `1a7ea23`.
- **Metodo:** revisione pura del codice di tutto il delta `1a7ea23..bbb9b15` (34 file), del brief, del brief comune, della
  sezione `.4a2` del piano e del report; letture mirate dell'engine (`AiAssistHost.forget/finish/stopAll`,
  `ProviderAttemptLifecycle`, `OpenAiCompatProvider`) e del codice PampAI che il delta tocca di riflesso (`UpdatesRoute`,
  `DurableFoundation`, `ResearchSources`, `MemoryRepository`). Niente Gradle, niente modifiche ai sorgenti.
  Nessun'altra critica `F4a2-*` letta.

## Verdetto: **NON SI UNISCE**

Il lavoro è ampio e in gran parte solido: schema v10 corretto e provato da una migrazione vera, `callerApp` senza testo,
tabella delle revoche giusta riga per riga, guardia anti-riapparizione di `forget` ben ragionata, pagine 4.0 pulite,
«Apri in <app>» difeso. Ma il tetto giornaliero AI-06 entra nel registro dei tetti **condiviso con i limiti del Profilo
(ricerca)** senza isolarsi da loro, e questo apre due regressioni gravi sui budget (rilievi 1 e 2) proprio nell'area che
il mandato chiede di blindare. Le correzioni sono piccole e locali (vedi sotto); dopo, per me, si unisce.

---

## Rilievi

### 1 · **Grave** — «Aggiornamenti del profilo» mostra e **sovrascrive** il tetto giornaliero come se fosse il «Limite globale»

- **File:** `feature-assistant/.../profile/UpdatesRoute.kt:45,81,173` (non toccato dal ramo, ma ora vede una riga nuova),
  `core-assistant/.../usage/SpendCapCoordinator.kt:113-121`.
- **Cosa succede:** `SpendCapCoordinator` scrive `BudgetCap(id = "spend-cap-daily", backgroundOnly = false, …)` nella
  stessa tabella `aria_budget_caps` che `UpdatesRoute` elenca per intero (`state.caps.forEach`) e da cui sceglie la riga da
  modificare per «Limiti globali»: `state.caps.filter { !it.backgroundOnly }.maxByOrNull { it.start }`.
- **Scenario concreto:** l'utente ha già un «Limite globale» (`profile-global`, inizio 1/12) e accende «50/giorno» in
  Consumi. In Profilo → Aggiornamenti vede una seconda riga «Limite globale salvato · 50 richieste ·
  9223372036854775807 token · Dal 7/12 all'8/12». Tocca «Limiti globali»: il foglio si apre precompilato con
  `spend-cap-daily` (inizio di oggi = il più recente). Salva → `onSave(BudgetCap(existing.id = "spend-cap-daily", …))`
  **sovrascrive il tetto di Consumi** con token, spesa e date scelti per la ricerca, mentre `profile-global` resta com'era.
  A mezzanotte `refreshIfDayChanged` riscrive la riga e i valori dell'utente spariscono; se in Consumi tocca «Nessuno»,
  `removeCap("spend-cap-daily")` cancella proprio il limite che aveva appena salvato nel Profilo.
- **Correzione:** in `UpdatesRoute`/`ProfileViewModel` escludere `SpendCapCoordinator.SPEND_CAP_ID` dall'elenco e dalla
  scelta di `existing` (o, meglio, tenere il tetto utente fuori da `capsFlow()` con un filtro sul DAO), e scegliere
  `existing` per id (`profile-global`/`profile-background`) invece che per `maxByOrNull { start }`. Una prova: con
  `profile-global` e `spend-cap-daily` presenti, il foglio «Limiti globali» modifica solo `profile-global`.

### 2 · **Grave** — I limiti di riserva da 128k (non validati) valgono per **tutti** i tetti in finestra: un tetto a token del Profilo smette di essere un tetto duro

- **File:** `core-assistant/.../runtime/RuntimeBudgetCoordinator.kt:152`, `core-assistant/.../usage/SpendCapCoordinator.kt:147-150`,
  `core-assistant/.../durable/BudgetLedger.kt:57-59,86-97`.
- **Cosa succede:** quando il tetto giornaliero è acceso, ogni tentativo in primo piano senza lease riceve
  `RuntimeAttemptBounds(inputTokens = 128_000, output)` da `FOREGROUND_REQUEST_CAP_BOUNDS`, **senza** i controlli di
  `ResearchAttemptBounds` (niente strumenti, niente immagini/documenti, niente ricerca web, finestra di contesto vera del
  modello). Quel limite finto viene poi usato dal registro contro **ogni** tetto in finestra, compreso un `profile-global`
  con `tokens < Long.MAX_VALUE` (lì `enforceTokens` resta vero). Il contratto della classe dice «Install only validated
  local model metadata/policy» e il registro era costruito per fallire chiuso (`UNBOUNDED_INPUT`).
- **Scenario concreto:** `profile-global` con 300 000 token oggi. Prima del ramo la chat sotto quel tetto era negata
  (`UNBOUNDED_INPUT`, nessuna politica valida per tool/immagini). Con «50/giorno» acceso, una domanda con un PDF da
  ~250k token e i tool attivi viene ammessa con una riserva di 128k+1500: il fornitore consuma 251k, la riga va in
  `OVERRUN`, e il tetto a token della persona è superato senza che il registro potesse impedirlo. Con un fornitore che non
  riporta l'uso, l'addebito resta la stima di 128k: il conto del tetto a token diventa sbagliato al ribasso.
- **Correzione:** il ripiego deve valere solo quando **tutti** i tetti in finestra sono a sole richieste (`tokens ==
  Long.MAX_VALUE && money == null`). La via più pulita è nel registro: un'ammissione «solo richieste» che non chiede limiti
  di token quando nessun tetto applicabile li conta, e `UNBOUNDED_INPUT` com'era appena c'è un tetto a token o a spesa.
  Così sparisce anche il rilievo 3. Prova: `profile-global` a token + tetto giornaliero → una chiamata con strumenti senza
  politica validata è ancora negata `UNBOUNDED_INPUT`.

### 3 · **Medio** — Col tetto acceso, ogni tentativo senza `max_completion_tokens` viene negato con un errore che non c'entra col tetto

- **File:** `SpendCapCoordinator.kt:147-150`, `RuntimeBudgetCoordinator.kt:152-155`; engine
  `ProviderAttemptLifecycle.kt:137` e `OpenAiCompatProvider.kt:46,94` (il parametro `max_completion_tokens` è fra quelli che
  il fornitore può togliere e riprovare).
- **Scenario:** con «20/giorno» acceso, un modello OpenRouter che rifiuta `max_completion_tokens` fa scattare il
  nuovo tentativo senza il parametro; `attempt.maxOutputTokens == null` → il ripiego torna `null` → `UNBOUNDED_INPUT`.
  La chat si ferma con «Esecuzione sospesa (UNBOUNDED_INPUT)» e l'app esterna riceve un errore generico, a tetto lontano.
  Senza tetto la stessa domanda passa (strada «uncapped»).
- **Correzione:** la stessa del rilievo 2 (ammissione a sole richieste che non chiede limiti di token); in alternativa un
  limite d'uscita di ripiego quando manca. Prova dedicata.

### 4 · **Medio** — Il tetto giornaliero diventa la «finestra globale» che sblocca gli aggiornamenti in sottofondo

- **File:** `BudgetLedger.kt:59` (`NO_GLOBAL_WINDOW`), `DurableFoundation.kt:31-32` (`backgroundBudgetReason`).
- **Cosa succede:** il lavoro automatico chiedeva una finestra globale (`!backgroundOnly`) scelta di proposito dalla persona
  in «Limiti globali». Ora basta il tetto di Consumi, che ha token e spesa illimitati.
- **Scenario:** la persona ha configurato solo «Limiti degli aggiornamenti» (tetto di sottofondo) e non quello globale, per
  cui gli aggiornamenti restavano fermi (`NO_BUDGET_WINDOW`). Accende «200/giorno» per la chat → gli aggiornamenti
  ripartono con l'unico tetto globale che conta solo le richieste. È un cambio di comportamento non dichiarato nel report.
- **Correzione:** escludere `SPEND_CAP_ID` dal requisito «finestra globale presente» (sia in `reserve` sia in
  `backgroundBudgetReason`), lasciandolo valere solo come tetto in più; oppure dirlo e farlo decidere ad Alessio.

### 5 · **Medio** — Cambio giorno: la corsa del gancio fa risorgere un tetto tolto, e un orologio che torna indietro blocca tutto

- **File:** `SpendCapCoordinator.kt:102-135`.
- **5a, corsa:** `refreshIfDayChanged` legge `activeLimit` **fuori** da `syncLock` e poi chiama `applyLimit(limit, now)`.
  Se a mezzanotte e qualche millisecondo una richiesta entra nel gancio mentre l'utente tocca «Nessuno» (o cambia da 20 a
  100), l'`applyLimit(null)` dell'utente finisce e subito dopo il gancio rimette il **vecchio** tetto. Le impostazioni dicono
  «nessun tetto» (la UI mostra `None`), il registro blocca davvero fino al riavvio. Correzione: ricontrollare
  `activeLimit`/`activeWindowEnd` dentro il lucchetto e non riapplicare se nel frattempo sono cambiati.
- **5b, orologio indietro:** il gancio rinnova solo se `now >= activeWindowEnd`. Se l'ora del telefono torna indietro oltre
  l'inizio della finestra (cambio manuale, correzione di rete), `now < start`: la riga è fuori finestra, `uncapped` è falso
  perché la riga esiste, e **ogni** richiesta in primo piano riceve `NO_GLOBAL_WINDOW` finché l'ora non torna o l'app non si
  riavvia. Correzione: rinnovare anche quando `now < activeWindowStart`.
- **5c (Basso):** `zone` è letta una volta alla costruzione del singleton: dopo un cambio di fuso il giorno si conta col
  fuso vecchio fino al riavvio.
- **5d (Basso):** in `applyLimit(null)` si toglie prima il ripiego e poi la riga (`:106` e `:108`): in quel momento una
  richiesta in primo piano trova la riga ma nessun ripiego e viene negata `UNBOUNDED_INPUT`. Invertire l'ordine.

### 6 · **Medio** — Le azioni delle due pagine fanno crollare l'app su un errore del database, e «Dimentica l'app» può restare a metà

- **File:** `AssistAppsViewModel.kt:135-160`, `FromAppsViewModel.kt:68-78`, `AssistRevocationCoordinator.kt:48-62`.
- **Cosa succede:** `viewModelScope.launch { revocations.forgetApp(pkg) }` e simili non hanno né `try` né un gestore.
  `AssistHistoryStore.inOrder` rilancia l'eccezione della DAO al chiamante, e `MemoryRepository.forgetFromApp/
  setAppBlocked` possono lanciare (I/O della cassaforte). Un'eccezione non gestita in `viewModelScope` chiude l'app.
- **Scenario:** disco pieno o `SQLiteException` durante «Dimentica l'app»: `host.forget` è già fatto (consensi revocati),
  `deleteApp` lancia, i ricordi dell'app e il blocco memoria **non** vengono toccati, e l'app si chiude. La persona riapre
  e vede la cronologia ancora lì, senza sapere che la revoca è a metà. Il brief dice «mai crash».
- **Correzione:** nel coordinatore eseguire tutti i passi anche se uno fallisce (raccogliere gli errori e rilanciare alla
  fine), nei ViewModel catturare e mostrare un `FluidInlineMessage`/notifica «Non sono riuscito a…» (solo codice). Prova:
  una DAO che lancia su `deleteByApp` → nessun crash, ricordi comunque tolti, errore visibile.

### 7 · **Medio** — Togliere «Blocca app» concede «Può chiedere» (e quindi anche le domande in sottofondo) senza chiederlo

- **File:** `AssistAppsRoute.kt:171`, `AssistAppsViewModel.kt:120-123`; engine `AiAssistHost.setBlocked` = `setAppConsent(if
  (blocked) Denied else Allowed)`.
- **Scenario:** la persona blocca Mail, poi spegne «Blocca app» pensando di tornare a «Da chiedere». Lo stato diventa
  `Allowed`: Mail può fare domande senza il foglio del primo sì e, per P-16, anche domande in sottofondo (che richiedono
  proprio `Allowed`). Il testo dell'interruttore non lo dice.
- **Correzione:** per lo sblocco chiamare `setAppConsent(pkg, NotAsked)` (l'ospite non ferma niente su `NotAsked`, quindi è
  sicuro), lasciando a «Può chiedere» la concessione esplicita; oppure dire nel sottotitolo che sbloccare consente.

### 8 · **Basso** — Guardia di `forget`: perdite silenziose possibili in casi limite

- **File:** `AssistHistoryStore.kt:89-104`.
- La logica regge sui due fronti che contano: le voci delle sessioni uccise passano da `record` **dentro** `host.forget`
  (sincrono: `stopAll → stop → finish → history.record`) e cadono sul contatore `revoking`; una fine naturale concorrente ha
  `atMillis` (preso sotto il lucchetto dell'ospite) ≤ al taglio e cade su `atMillis < cutoff` o su `!isAllowed()`. Una nuova
  domanda dopo una nuova autorizzazione (il foglio scrive `Allowed` in modo permanente,
  `AiAssistConsent.kt:249`) passa. Non vedo falsi negativi.
- **Falsi positivi residui:** (a) se l'ora del telefono torna indietro dopo un «Dimentica», le voci nuove con
  `atMillis < cutoff` si perdono, anche ad app riautorizzata, fino a quando l'ora non supera il taglio; (b) le voci scartate
  non lasciano nessuna riga in `diagnostics`, quindi la perdita è invisibile; (c) il ramo
  `atMillis == cutoff && outcome == ConsentRequired` (`:102`) è irraggiungibile in pratica (con `Allowed` una voce con quel
  taglio esatto non può venire dalla sessione uccisa) e confonde chi legge; (d) `forgotten` non si svuota mai (piccolo, ma
  resta per tutta la vita del processo). Suggerito: dopo il taglio confrontare un numero di generazione invece dell'ora, o
  togliere la guardia appena la coda ha eseguito `deleteApp`; annotare in diagnostica «voce scartata dopo Dimentica».
- **Prove:** `forgetAppRevokesAllAndKeepsChats` copre solo il ramo `revoking > 0` (con un `delay(150)`); mancano il ramo
  post-`endForget` (fine concorrente) e «Dimentica → riautorizza → la voce nuova si salva».

### 9 · **Basso** — Stato del tetto e «oggi» fermi alla mezzanotte

- **File:** `SpendCapCoordinator.kt:87`, `UsageViewModel.kt:121`.
- `observeStatus()` calcola la finestra una volta per valore del tetto; `todayEvents` una volta per ViewModel. Con Consumi
  aperto a cavallo della mezzanotte la pagina continua a dire «Tetto giornaliero raggiunto … ferme fino a domani» quando il
  registro ha già rinnovato la finestra (o viceversa). Si sistema da solo riaprendo la pagina dopo 5 s; una `ticker` di
  mezzanotte (o `flatMapLatest` su un flusso del giorno) lo chiude.

### 10 · **Basso** — `setDailyCap` nasconde ogni errore e può lasciare impostazioni e registro disallineati

- **File:** `UsageViewModel.kt:142-145`, `SpendCapCoordinator.kt:66-70`.
- `runCatching` inghiotte anche la `CancellationException` e qualsiasi errore di `applyLimit`; le impostazioni sono già
  scritte, quindi la UI (che legge le impostazioni) mostra un tetto che il registro non applica fino al prossimo avvio.
  Mostrare l'errore e riallineare (o scrivere le impostazioni dopo il registro).

### 11 · **Basso** — «Apri in <app>»: rinforzi possibili

- **File:** `AppMetaCache.kt:93-120`, `FromAppsRoute.kt:320,402`.
- Va bene: solo schemi con host, lista nera ampia (`file`, `javascript`, `content`, `intent`, `data`, …), niente
  credenziali né caratteri di controllo, `setPackage(entry.app)` (il pacchetto viene dall'uid verificato dell'ospite),
  `runCatching` su `startActivity` (copre `ActivityNotFoundException` e `SecurityException`), feedback gentile.
- Da rinforzare: (a) aggiungere `CATEGORY_BROWSABLE`, così l'Intent raggiunge solo attività pensate per i link e non
  qualunque attività esportata con un filtro `VIEW`; (b) si convalida con `java.net.URI` e si apre con `android.net.Uri`:
  due parser diversi (es. `https://a@b@c` passa come autorità «registry» e Android lo legge con un altro host). Con
  `setPackage` il danno è nullo, ma conviene convalidare sullo stesso `Uri` che si apre; (c) per le voci `untrusted == true`
  valutare di non offrire l'azione o di mostrare l'indirizzo prima.
- Promessa 6: domanda, risposta, titolo e ricevute sono `Text` semplici, senza `AnnotatedString`, link automatici o
  immagini; la prova verifica che `![img](https://…)` resta testo. **Coperta.**

### 12 · **Basso** — Igiene 4.0 e UI

- `FromAppsRoute.kt:336-346`: il segno «In sottofondo» è fatto a mano con `Text` Material3 + `secondaryContainer`; l'engine
  ha `FluidStatusBadge`/`FluidBadge`. `AssistAppsRoute.kt:329-333`: `Icon` Material3 con `MaterialTheme.colorScheme`. Non
  sono componenti strutturali raw vietati (niente `AlertDialog`, `Switch`, `Card`, niente `motif`; le firme `HIDDEN` di
  `FluidListRow` non sono raggiungibili da sorgente), ma il brief chiede componenti 4.0.
- Azioni doppie: in «Dalle app» «App che usano PampAI» e «Svuota tutto» stanno sia nella barra sia in una riga di chip; in
  «App che usano PampAI» il nome dell'app compare due volte (`FluidSectionHeader` + `FluidListRow`); pagina e file hanno sia
  l'interruttore sia i chip Consenti/Chiedi/Nega.
- Il banner di diagnostica (`FromAppsRoute.kt:175`) resta per tutta la vita del processo (le righe non si azzerano dopo
  una scrittura riuscita) e mostra la riga interna in italiano tecnico. Nessun testo dell'utente: **ok** sul vincolo.
- «App che usano PampAI» legge `observeAll()` con tutti i testi delle voci solo per contarle: per 200+ voci una
  `COUNT … GROUP BY app` basterebbe.
- Con la cassaforte illeggibile `observeBlockedApps()` è vuoto e l'interruttore «Può proporre ricordi» si mostra acceso
  anche per un'app bloccata.

### 13 · **Basso** — Etichette e conteggi

- `UsageViewModel.kt:229`: «PampAI (chat)» raccoglie tutti gli eventi con `callerApp == null` (ricerca, titoli, aiuto web,
  dopo-turno), non solo la chat. Meglio «PampAI».
- Il tetto conta i **tentativi** del registro (`aria_attempts`), la sezione «Per app» gli eventi di `usage_events`: una
  domanda con tool e failover vale più «richieste» del tetto; due numeri diversi nella stessa pagina. Una riga di spiegazione
  evita la sorpresa. Il nome AI-06 è «tetto di spesa», qui è un tetto di richieste (scelta ammessa dal brief, da dire ad
  Alessio).

### 14 · **Basso** — Buchi nelle prove

- Nessuna prova per: cambio giorno e corsa del gancio (5), convivenza con `profile-global`/`profile-background` (1, 2, 4),
  tentativo senza `max_completion_tokens` (3), ViewModel reale di «App che usano PampAI» (la prova UI usa un `refresh()`
  manuale, non il `revision` del ViewModel), il cablaggio di produzione di `revokeSourceGrant` (la prova inietta
  `foundation.revoke`, non `ResearchSources.revoke`, che invalida anche le ricevute e le letture in memoria), «senza aprire
  finestre» per lo sfondo senza consenso.
- Le prove esistenti sono vere e non tautologiche: `Migration9To10Test` parte da `9.json` reale con righe e rilegge via Room;
  `capBlocksAt100PercentBeforeNetwork` conta le chiamate HTTP del server finto da chat e da app; D9 usa una sentinella nel
  prompt inviato.

---

## Cose verificate e giuste (senza rilievi)

- **Schema:** `PAMPAI_DB_VERSION = 10`; `UsageEventEntity.callerApp: String? = null` + `Index("callerApp")`;
  `AutoMigration(9, 10)`. `git diff 1a7ea23..5bb95dd` vuoto su `7.json`, `8.json`, `9.json`. `10.json` JSON valido:
  versione 10, hash `f7221b12…`, 25 tabelle, `usage_events` con `callerApp TEXT` nullable e
  `index_usage_events_callerApp`; tutte le altre 24 tabelle identiche a `9.json` (confronto strutturale).
- **`callerApp`:** solo `call.caller.packageName` (pacchetto verificato dall'uid); `history = none` → `sink(record = false)`
  → nessuna riga, provato.
- **Revoche:** `forgetApp` non tocca conversazioni né messaggi; `clearAppHistory` non tocca consensi né domande in corso;
  `forgetAppMemories` solo `forgetFromApp`; `revokeSourceGrant` in produzione passa da `ResearchSources.revoke` (ricevute,
  letture catturate, `foundation.revoke`, `forgetGrantInMemory`) più un secondo `forgetFromGrant` idempotente, senza
  toccare consensi o cronologia. Con la cassaforte illeggibile `forgetFromApp` ripiega su Room con l'intento durevole e
  `setAppBlocked` resta nel registro: comportamento corretto.
- **`removeCap`** cancella solo per id (`DELETE … WHERE id=:id`), e il coordinatore passa solo `spend-cap-daily`.
- **Allentamento `UNKNOWN_PRIOR_TOKENS`:** riguarda solo tetti con `tokens == Long.MAX_VALUE`; `UpdatesRoute` non può
  produrne uno realistico. Nessun buco sui tetti esistenti per questa parte.
- **Conteggio 80/100:** UI e registro sommano lo stesso `chargedRequests` nella stessa finestra; `NOT_DISPATCHED` e i
  rilasci valgono 0, `UNCERTAIN`/`ERROR_OBSERVED`/`OVERRUN`/`UNCAPPED_*` valgono 1; il registro nega a `used + 1 > cap`, la
  UI dice `Blocked100` a `used >= cap`: coerenti. Le scritture concorrenti passano da transazioni Room.
- **PA-22:** `SpendCapStartupStep` è leggero (`Provider`), gira dentro `DataStartup` su IO, `once = false` (si rifà a ogni
  giro e dopo «Riprova»); le domande delle app aspettano `DataStartupState.Ready` (`AssistReadiness`), i worker
  `ensureStarted()`.
- **Sottofondo:** `purpose = "assist-background"` è solo un'etichetta della riga (`grep`: nessun confronto sul valore);
  passa dallo stesso `budgets.foreground` e quindi dal tetto; rifiuto senza consenso con zero chiamate; `origin` e
  `callerApp` salvati; segno in UI. Provato.
- **Deep-link:** extra letti in `runCatching`, rimossi subito (anche alla rotazione l'`Intent` è lo stesso oggetto
  modificato), onboarding → la richiesta cade, `launchSingleTop`, filtro per app ignorato se il pacchetto non è fra i gruppi.
- **Thread:** nomi e icone su `Dispatchers.IO` con cache; liste con chiavi stabili (`entry-<requestId>`, `group-*`,
  `app-*`); niente lavoro pesante in composizione oltre a una convalida di `Uri` per voce, memorizzata.
- **R8:** nessuna riflessione, serializzazione o nome per stringa nelle classi nuove; ViewModel Hilt standard. Il report
  dichiara `:app:assembleProva` con R8 riuscito sulla VM (non verificabile da qui).
- **Engine:** `git diff -- engine engine.properties` vuoto, sottomodulo a `31ca700`, pulito.

## Tabella requisiti A–F

| Area | Requisito | Stato | Note |
|---|---|---|---|
| A | v10, `callerApp` + indice, `AutoMigration(9,10)`, `10.json`, 7/8/9 invariati | ✅ | migrazione vera da `9.json` |
| A | `callerApp` popolato senza testo; `history = none` non scrive | ✅ | |
| B | Pagina «App che usano PampAI», accesso da Impostazioni e da «Dalle app» | ✅ | |
| B | 4 controlli + blocco, D9 spiegato | ⚠️ | sblocco = `Allowed` (7); errori non gestiti (6) |
| B | 3 azioni con `FluidAlert` | ✅ | con il limite del rilievo 6 |
| C | «Dalle app» 4.0, raggruppata, `observeAll`, diagnostica senza testo | ✅ | igiene minore (12) |
| C | Testo semplice (Promessa 6), «In sottofondo», «Apri in <app>» sicuro | ✅ | rinforzi (11) |
| C | Cancellazione voce/app/tutto; deep-link | ✅ | crash su errore DB (6) |
| D | 4 revoche + D9 + guardia `forget` | ✅ | casi limite della guardia (8) |
| E | «Per app» in Consumi | ✅ | etichetta (13) |
| E | Tetto 80/100 prima della rete per chat e app | ⚠️ | funziona da solo, **rompe la convivenza con i tetti del Profilo (1, 2, 4)**, negazioni spurie (3), corse al cambio giorno (5) |
| F | Sottofondo: consenso, stessi tetti, `origin`, `callerApp`, segno UI | ✅ | |

## Tabella delle revoche (verificata sul codice)

| Operazione | Consensi Assist | Domande in corso | `assist_history` | Hook chat/file | Ricordi | Grant fonte | Chat PampAI | Esito |
|---|---|---|---|---|---|---|---|---|
| `forgetApp(pkg)` | revocati (`host.forget`) | fermate dentro `forget` | cancellata, guardia anti-riapparizione | sì | `forgetFromApp` + `setAppBlocked(false)` | no | intatte | ✅ (ma non atomica e senza gestione errori, 6) |
| `clearAppHistory(pkg)` | intatti | intatte | cancellata | sì | intatti | no | intatte | ✅ |
| `forgetAppMemories(pkg)` | intatti | intatte | intatta | no | `forgetFromApp` | no | intatte | ✅ |
| `revokeSourceGrant(id)` | intatti | intatte | intatta | no | `forgetFromGrant` | `ResearchSources.revoke` (DB + ricevute + letture) | intatte | ✅ (prova usa un cablaggio diverso, 14) |
| D9 / PA-21 | — | — | — | — | proporre ≠ usare; prompt app senza ricordi personali | — | — | ✅ (provato solo con `tools = none`) |

## Correzioni minime per unire

1. Rilievo 1: tenere `spend-cap-daily` fuori da `UpdatesRoute` (elenco e scelta di `existing` per id).
2. Rilievi 2 e 3: ammissione «solo richieste» quando ogni tetto in finestra è a sole richieste; altrimenti nessun ripiego.
3. Rilievo 4: il tetto giornaliero non conta come «finestra globale» per il lavoro automatico (o decisione esplicita di
   Alessio).
4. Rilievo 5a/5b: ricontrollo nel lucchetto e rinnovo anche con orologio indietro.
5. Rilievo 6: niente crash e revoca completa anche con un passo fallito.

Con prove dedicate per 1–5. I rilievi da 7 in giù possono andare in un giro successivo, il 7 preferibilmente subito
(una riga).
