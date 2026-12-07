# Brief · F12.pampai.3 — La memoria che funziona

Leggi prima per intero `docs/piano-4.0/brief-comune.md`, poi questo brief. Se qualcosa differisce, vince questo brief.
Il riferimento di progetto è `docs/piano-4.0/piano.md` (§ F12.pampai.3, § 4, § 11 D4/D9).

## Contesto e coordinate

- **Worktree:** `D:\t3-worktrees\pampai\f12-3`
- **Ramo:** `f12/3-memoria` (partito da `main` `934dad3`, con `F12.pampai.1a` + `F12.pampai.1b` unite e `engine/` alla R32 `610f78c5cb09c16f31b7b37354e10be2e1ff4a08`)
- **`local.properties`:** già configurato con `pampai.buildRoot=D:/pampai-build/f12-3`. **Non stamparlo né copiarlo mai.**
- **`engine/`:** NON toccarlo mai. Se trovi un difetto nell'engine, segnalalo nel report con file e riga.
- **Database Room:** questo è l'UNICO ramo aperto che modifica lo schema. La nuova versione è **`PAMPAI_DB_VERSION = 8`** (migrazione `7 → 8`). Lo schema esportato `core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/8.json` e la prova di migrazione `7.json → 8` vanno nello stesso commit della modifica allo schema.
- **Report finale:** `docs/piano-4.0/F3-report.md` sul tuo ramo (committato prima di chiudere il turno).
- **Regola Gradle:** TUTTE le build solo tramite `gradle-slots` (da dentro `D:\t3-worktrees\pampai\f12-3`, `--no-daemon --no-watch-fs --max-workers=2`).
- **Nomi dei test Robolectric:** tienili brevi (sotto ~50 caratteri) perché su Windows i percorsi temporanei sono soggetti al limite di 260 caratteri.

---

## Obiettivo

Sostituire la vecchia memoria piatta su Room con il sistema completo della memoria del Fluid Engine 4.0 (`engine-ai-memory` + `engine-ai-ui`), fondendo in una memoria unica i vecchi ricordi (`memories`) e il profilo della ricerca (`aria_profile`), con difese rigorose per non perdere né duplicare mai i dati di Alessio, estrazione automatica dopo-turno, card «Ho ricordato…» / «Vuoi che lo ricordi?» con Annulla persistente in chat, pagina «Cosa ricordo di te» (`FluidMemoryPage`) e pagina dedicata per i promemoria.

---

## Requisiti dettagliati (tutti obbligatori)

### 1. Moduli dell'engine (`engine-search` e `engine-ai-memory`)
- Aggiungi `engine-search` (richiesto da `engine-ai-memory`) ed `engine-ai-memory` in `settings.gradle`, `engine.properties` (`engine.modules`) e nei `build.gradle` dei moduli che li usano (`core-assistant/build.gradle`, e `feature-assistant/build.gradle` se necessario).
- Controlla che la build `debug`, `prova` (R8) e il manifest `release` passino senza problemi (verifica eventuali regole ProGuard/consumer già portate da `engine-ai-memory`/`engine-search`).

### 2. Schema Room v7 → v8 (senza cancellare tabelle esistenti)
- Alza `PAMPAI_DB_VERSION = 8` in `core-assistant/.../db/PampaiDatabase.kt` con `AutoMigration(from = 7, to = 8)` (o migrazione SQL compatibile con `MigrationTestHelper` su Windows con driver SQLite — vedi commento in `DatabaseModule.kt:305–314`).
- **Non cancellare** le tabelle `memories`, `aria_profile`, `aria_dependencies`, `aria_evidence`, `aria_grants`, `aria_exclusions`: restano sul disco come paracadute.
- Colonne aggiunte:
  1. `messages.memoryNoticesJson: String? = null` (`@ColumnInfo(defaultValue = "NULL")`) per salvare le card «Ho ricordato…» / «Vuoi che lo ricordi?» legate alla risposta dell'assistente, così sopravvivono al riavvio;
  2. `memories.forgotten: Boolean = false` (`@ColumnInfo(defaultValue = "0")`) per marcare come dimenticata una riga di Room quando l'utente cancella un ricordo passato (`legacy-<id>` o «Dimentica tutto»), così un eventuale nuovo passaggio futuro (se la cassaforte si perdesse) non lo fa risorgere. Nota: `AiMemoryLegacyImport.columns` verifica solo la presenza delle 5 colonne originali, quindi questa colonna aggiuntiva è compatibile.
- Esporta e committa `8.json` (`core-assistant/schemas/dev.pampa.pampai.core.assistant.db.PampaiDatabase/8.json`).

### 3. `MemoryModule` e apertura sicura della cassaforte (`AiMemoryBook`)
- Crea `core-assistant/.../di/MemoryModule.kt` (e un gestore/holder dedicato in `core-assistant/.../memory/`, es. `MemoryBookManager` o `MemoryVault`) che:
  - apre `AiMemoryBook.open(context, config)` **una sola volta su IO** (mai sul thread principale!), in modo pigro o guidato da `DataStartup`;
  - espone lo stato della memoria (pronta con `AiMemoryBook` aperto vs **cassaforte illeggibile / sola lettura** con motivo dell'errore da mostrare in UI);
  - espone `AiMemoryInbox` collegato allo stesso `AiMemoryBook` (già pronto per `.4a1`);
  - **Difesa cassaforte che non si apre (`AiMemoryBook.open` lancia un'eccezione, `AiMemoryBook.kt:836–848`):**
    - PampAI **non scrive niente** sulla cassaforte, **non azzera mai** il file e **non presenta una memoria vuota che copre quella vecchia**;
    - mostra un avviso chiaro all'utente (in «Cosa ricordo di te» e nei punti di gestione) e ripiega in **sola lettura** sui ricordi non dimenticati di Room (`memories WHERE forgotten = 0`), rifiutando le mutazioni sulla cassaforte finché non torna leggibile.
- **Estrattore dopo-turno (`AiMemoryExtractor`):**
  - usa il modello del router (`provider.model(ModelTier.ROUTER)`) del provider effettivo (avvolto da `FreeOnlyGuard` — rispetta PA-06 «Solo modelli gratuiti»! — e contabilizzato nel budget tramite `RuntimeBudgetCoordinator`);
  - passa un `AiUsageSink` verso `UsageRepository` (solo numeri di token/richieste, **mai** testo dei ricordi o del turno);
  - **mai** collegato ad `AiDiagnosticsLog` né ai log `Log.*`: la memoria resta completamente fuori dalla diagnostica.

### 4. Passaggio di ricordi e profilo dentro `DataStartup` (PA-22)
- Aggiungi un `DataStartupStep` registrato in Hilt (`@Binds @IntoSet`, `order = 20`, dopo `DatabaseStartupStep` `0` e `FreeOnlyStartupStep` `10`), leggero da costruire (dipendenze pesanti via `Provider` / `Lazy`, lavoro solo su IO, idempotente).
- **Difese dei dati (obbligatorie prima di migrare o segnare qualsiasi cosa):**
  1. **Stop su archivio sospetto:** il passaggio **non parte e non segna niente** se `DatabaseRecovery` ha un avviso aperto di problema (`notice.value != null` — es. `CORRUPTION_SEEN`, `BACKUP_FAILED` — oppure se `memories` è vuota e c'è una storia di `RESET`/`KEPT_IN_PLACE` o un file `broken-*` nella cartella dei database!).
  2. **Stop su cassaforte illeggibile:** se `AiMemoryBook.open` fallisce, il passo non segna niente, lascia la memoria in fallback sola lettura da Room e non fa fallire l'intero avvio dell'app (o gestisce l'avviso senza bloccare l'utente fuori dalle sue chat, mantenendo l'avviso visibile nella pagina Memoria e impedendo scritture). Chiarisci e testa questo comportamento.
  3. **Due segni distinti e persistenti** (es. in `SharedPreferences` o file di stato separati per archivio): `memoriaPassata = 7` e `profiloPassato = 7`, scritti **solo dopo** che il rispettivo passaggio e la verifica del conto sono riusciti.
- **Passaggio ricordi (`memories` → `book.importLegacy`):**
  - legge da `MemoryDao` le righe con `forgotten = 0`, le trasforma in `AiMemoryLegacyRow`, chiama `book.importLegacy(rows)`;
  - verifica il conto esatto `res.imported + res.alreadyImported + res.duplicates + res.empty == rows.size` (attenzione: una riga che sembra un segreto via `AiMemoryPolicy.looksSecret` è contata in `secretLike` ed entra in `imported`, non altera il conto: verificalo con un test dedicato!);
  - solo a conto esatto segna `memoriaPassata = 7`. La seconda apertura non produce doppioni.
- **Passaggio profilo (`aria_profile` → `book.importProfile`):**
  - prima controlla `aria_exclusions`: se esiste anche una sola esclusione **da chiarire** (`unmapped == true` o priva di `field`/`grantId`/`recordKey` come in `AiMemoryLegacyImport.readProfile`), **il passaggio del profilo non parte e non segna `profiloPassato = 7`** (aspetta che l'utente la chiarisca, senza bloccare il passaggio dei ricordi di `memories`!);
  - altrimenti legge `aria_profile`, `aria_dependencies`, `aria_evidence` (solo `valid != 0`), `aria_grants`, `aria_exclusions` dai DAO di Room, risolve `labelFor` (nome leggibile dell'app) e `label` (etichetta leggibile del campo, riusando le stesse etichette di `ProfilePresenter`/profilo), chiama `book.importProfile(rows, exclusions, label)`;
  - verifica il conto `res.imported + res.alreadyImported + res.duplicates + res.empty + res.inactive + res.excluded == rows.size`, e solo a conto esatto segna `profiloPassato = 7`. La seconda apertura non produce doppioni.

### 5. `MemoryRepository`, strumenti (`AriaTools`), prompt e D4 = B
- **`C/db/MemoryRepository.kt`:** diventa adattatore sottile sopra `AiMemoryBook` (e fallback sola lettura da `MemoryDao` se la cassaforte non si è aperta). Espone sia l'API usata dai chiamanti sia le operazioni complete del book (`observeMemories`, `observePending`, `observeNotices`, `observeExclusions`, `observeBlockedApps`, `observeAutoSave`, `vaultProblem`, `prompt(question)`, `remember`, `correct`, `setPinned`, `forget`, `forgetAndExclude`, `forgetAll`, `forgetFromApp`, `forgetFromGrant`, `setAppBlocked`, `setAutoSave`, `includeExclusion`, `answer`, `undo`, `afterTurn`).
- **Dimentica sincronizzato con Room:** quando si dimentica un ricordo `legacy-<id>` (via `forget`, `dimentica`, `forgetAndExclude`, `undo` o `forgetAll`), aggiorna anche `memories.forgotten = true` in Room (per quel singolo `id`, o per tutte le righe in caso di `forgetAll`), così un eventuale nuovo passaggio se la cassaforte si perde non fa mai tornare il ricordo dimenticato! Quando si dimentica/revoca un ricordo del profilo (`profile-<id>`, `forgetFromApp`, `forgetFromGrant`, `forgetAll`), sincronizza/marca coerentemente anche il lato `aria_profile` / `DurableFoundation` se presente.
- **`C/tools/aria/AriaTools.kt`:**
  - `ricorda`: salva tramite `MemoryRepository` / `AiMemoryBook.remember` rispettando chat temporanee, `TurnPrivacy`, `confirmSafety` su letture esterne (inclusi app collegate ed `EXTERNAL_READERS`), e gestendo esplicitamente il rifiuto segreti (`OutcomeRefused`, messaggio chiaro al modello senza salvare nulla);
  - `dimentica`: conferma obbligatoria, cancella per corrispondenza o tutto tramite `MemoryRepository` (aggiornando anche `memories.forgotten` in Room);
  - `memoria_elenco`: elenca i ricordi dal book rispettando `TurnPrivacy.storedKnowledgeAllowed == false`.
- **Prompt e D4 = B (risposta di Alessio del 6/12):**
  - In `AssistantEngine.kt`, il blocco dei ricordi resta nel prompt di sistema (passerà in `turnContext` in `.2a`), costruito con **`memory.prompt(question)`** (`book.prompt(question)`), sempre vuoto a schermo bloccato (`locked`) o se `!storedKnowledgeAllowed(question)`.
  - **D4 = B («Aria lo vede finché non chiudi quella conversazione; dalla conversazione dopo no»):** per una conversazione già aperta in memoria (`memoryConversations`), mantieni lo snapshot del blocco ricordi di quella sessione di conversazione così cancellare un ricordo non invalida la cache/storia della conversazione ancora aperta; alla chiusura della conversazione o in una nuova conversazione (e al riavvio) il blocco si rilegge fresco dal book e il ricordo cancellato non compare più! (Se nella stessa conversazione viene aggiunto un nuovo ricordo con `ricorda` o il turno successivo parte da una conversazione nuova/riaperta, usa il blocco aggiornato; in ogni caso una cancellazione non fa risorgere il ricordo in `AiMemoryBook` né nelle altre conversazioni.)

### 6. Dopo-turno (`afterTurn`) e card «Ho ricordato…» / «Vuoi che lo ricordi?» in chat
- In `AssistantEngine.kt`, dopo una risposta riuscita (`Done`):
  - **Guardie tassative (mai dopo-turno quando anche una sola è vera):**
    - chat temporanea (`stored.temporary == true`);
    - telefono bloccato (`locked == true`);
    - turno privato / con dati privati (`turnPrivacy.privateTurn == true`);
    - «Condividi» (`stored.source == "share"`) senza conferma esplicita dell'utente;
    - domanda senza memoria (`!storedKnowledgeAllowed(question)` o `onlyProvidedContent(question)`);
    - domanda arrivata da un'altra app (PA-21 / D9 = A: prevedi un flag esplicito su `AssistantRequest`, es. `fromExternalApp: Boolean = false`, che spegne sia il blocco memoria nel prompt sia il dopo-turno!);
    - letture esterne non sicure nel turno (`traced.traces` con strumenti esterni/app: passa il flag `externalContent` / rispetta `AiMemoryPolicy.automaticSkip`!).
  - Costruisce `AiMemoryTurn` passando **solo** `userText` e l'inizio della risposta precedente (`previousAnswer`, mai risultati tool, pagine, schermo, notifiche o allegati).
  - Esegue `afterTurn` su IO (in `runtime.scope`, protetto da `FreeOnlyGuard` e `RuntimeBudgetCoordinator`, senza mai bloccare la pubblicazione di `Done` né fallire la risposta se l'estrattore fallisce).
  - Salva gli `AiMemoryNotice` prodotti nella colonna `messages.memoryNoticesJson` del messaggio assistente in Room (serializzati con `kotlinx.serialization`) e li espone alla UI.
- **Card in chat (`F/chat/ChatMessages.kt`, `ChatViewModel.kt`, `ChatRoute.kt`):**
  - Sotto ogni risposta assistente che ha `memoryNotices` non vuoti, mostra `FluidMemoryNoticeCard` (con `FluidMemoryStrings.of(fluidLanguage())`).
  - Sincronizza le card salvate in `messages.memoryNoticesJson` con lo stato corrente di `book` (per `undone`, `declined`, `stale`, `canUndo`), e quando l'utente tocca **Annulla**, **Ricorda** o **No**:
    - chiama `memory.undo(noticeId)` o `memory.answer(noticeId, accept)` (che funziona anche dopo un riavvio dell'app!);
    - aggiorna `messages.memoryNoticesJson` in Room col nuovo stato della card (es. `undone = true`, oppure da `KindAsk` a `KindSaved`/`declined`);
    - **Esiti R29/R32 obbligatori:** se `answer` restituisce **`OutcomeNotFound`** (domanda scaduta) o **`OutcomeRefused`** (sembra una chiave), mostra un avviso/notifica chiara all'utente (`FluidNotification` / stato aggiornato sulla card che spiega «Questa proposta è scaduta» / «Non salvo ciò che sembra una chiave o una password») e aggiorna la card così non offre più «Ricorda / No»!
  - Tocco sulla card apre la pagina «Cosa ricordo di te» (`Routes.Memory`).

### 7. La ricerca scrive nella memoria (seguendo «Ricorda da solo»)
- In `core-assistant/.../research/` (`ResearchRunner.kt`, `ResearchProfile.kt` e punti collegati):
  - i fatti nuovi prodotti dalla sintesi della ricerca (al posto di scrivere soltanto nella vecchia `aria_profile`) vengono proposti/salvati nella memoria unica (`AiMemoryBook` tramite `MemoryRepository`) con `AiMemorySource.research(app, appLabel)`, prove (`AiMemoryEvidence`), `limitations`, `derivedBy`, `origin`;
  - **rispetta «Ricorda da solo» (`book.autoSave`):** con `autoSave = true` salva subito (con avviso e Annulla); con `autoSave = false` (di serie) li propone come domande «Da confermare» (`pending`) e non li salva da solo!
  - rispetta tutte le esclusioni (`book.exclusions`), i consensi della ricerca (`profilingConsent`, `ResearchAcceptance`), e la revoca `forgetFromGrant` / `forgetFromApp`.
  - **Attenzione ai test esistenti:** non rompere le garanzie di `ResearchRunnerTest`, `ResearchAcceptanceTest`, `MemoryClassificationIntegrationTest`, `DurableFoundationTest`; dove la lettura/scrittura del profilo si integra con `AiMemoryBook`, mantieni piena coerenza e compatibilità con il contratto di `TurnPrivacy` e `ResearchAcceptance`.

### 8. UI: «Cosa ricordo di te» (`FluidMemoryPage`) e pagina Promemoria separata
- **`F/memory/MemoryRoute.kt` e `MemoryViewModel.kt`:**
  - Sostituisci la vecchia schermata custom con **`FluidMemoryPage`** di `engine-ai-ui` (`dev.antigravity.fluidengine.aiui.memory.FluidMemoryPage`, `FluidMemoryActions`, `FluidMemoryStrings.of(fluidLanguage())`).
  - Collega TUTTE le azioni di `FluidMemoryActions`: `add`, `correct`, `setPinned`, `forget`, `forgetAll`, `forgetFromApp`, `setAppBlocked`, `answer` (gestendo `OutcomeNotFound` e `OutcomeRefused` con notifica chiara!), `setAutoSave`, `forgetAndExclude`, `include`.
  - Se la cassaforte è illeggibile (`vaultProblem != null`), mostra un avviso chiaro in cima (sola lettura da Room, nessuna scrittura distruttiva).
- **Pagina Promemoria separata (`F/memory/RemindersRoute.kt` o `F/reminders/RemindersRoute.kt`):**
  - Sposta la sezione Promemoria fuori da `MemoryRoute` in una pagina dedicata con rotta `Routes.Reminders` (in `PampaiRoot.kt`), raggiungibile dal menu/profilo/impostazioni (aggiorna le voci di navigazione in `ProfileRoute.kt`, cassetto/impostazioni: «Cosa ricordo di te» → `Routes.Memory`, «Promemoria» → `Routes.Reminders`).
- **`F/profile/ProfileRoute.kt`:**
  - Aggiorna la voce «Memorie e promemoria» separandola in «Cosa ricordo di te» (`Routes.Memory`) e «Promemoria» (`Routes.Reminders`), e mostra chiaramente lo stato di eventuali esclusioni da chiarire (`unmapped`) che tengono fermo il passaggio del profilo (con azione per chiarirle/sbloccare il passaggio).

### 9. Le revoche sulla memoria (tabella `.4a2`, lato memoria)
- Implementa e testa esplicitamente tutte le revoche lato memoria:
  - «Dimentica l'app» (`forgetFromApp(pkg)` + `setAppBlocked(pkg, true)` dove richiesto);
  - «Togli i ricordi di quest'app» (`forgetFromApp(pkg)`);
  - «Revoca la fonte» (`forgetFromGrant(grantId)` collegato anche alla revoca di un `SourceGrant` in `ProfileViewModel` / `DurableFoundation`!).
- Ricorda: `AskInput(strictToolExecution = true)` deve restare acceso ovunque, e `FreeOnlyGuard` deve proteggere anche `AiMemoryExtractor`.

---

## File principali (proprietà)

- Build/engine: `settings.gradle`, `engine.properties`, `core-assistant/build.gradle`, `feature-assistant/build.gradle`
- Core: `C/di/MemoryModule.kt` (nuovo), `C/memory/` (nuovo, holder/migration/codec), `C/db/PampaiDatabase.kt`, `C/db/MemoryRepository.kt`, `C/db/ConversationsRepository.kt`, `C/db/DatabaseRecovery.kt` (solo lettura/query se serve), `C/startup/` (nuovo `MemoryMigrationStartupStep`), `C/runtime/AssistantEngine.kt`, `C/runtime/AssistantRuntime.kt`, `C/tools/aria/AriaTools.kt`, `C/research/` (`ResearchRunner.kt`, `ResearchProfile.kt`, ecc.), `core-assistant/schemas/.../8.json`
- UI: `F/memory/MemoryRoute.kt`, `F/memory/MemoryViewModel.kt`, `F/memory/RemindersRoute.kt` (nuovo), `F/chat/ChatMessages.kt`, `F/chat/ChatRoute.kt`, `F/chat/ChatViewModel.kt`, `F/profile/ProfileRoute.kt`, `F/profile/ProfileViewModel.kt`, `F/PampaiRoot.kt`, `F/history/` o `F/settings/` (solo link alle rotte Memoria / Promemoria)
- Test: nuovi test unitari/Robolectric in `core-assistant`, `feature-assistant`, `app` (prima rossi sulla base, poi verdi!).

---

## Prove d'uscita obbligatorie (prima rosse, poi verdi)

1. **Migrazione Room `7.json → 8` (`MigrationTestHelper`):** database v7 vero con righe inventate realistiche (conversazioni ad albero, allegati, ricordi `memories` inclusa una riga che sembra una chiave `AiMemoryPolicy.looksSecret`, profilo `aria_profile` + `aria_evidence` + `aria_grants` + `aria_exclusions`), migrazione a v8 senza perdite, `memories.forgotten = 0`, `messages.memoryNoticesJson = NULL`.
2. **Passaggio `importLegacy` + `importProfile` dentro `DataStartup`:**
   - conto esatto verificato anche con una riga che sembra una chiave (`looksSecret`);
   - seconda apertura dell'app / secondo giro: zero doppioni;
   - esclusioni `unmapped`: il passaggio del profilo aspetta e non segna `profiloPassato = 7`, mentre `memories` può passare; chiarita l'esclusione, al giro dopo il profilo passa.
3. **Difese dei dati:**
   - con avviso aperto in `DatabaseRecovery` (`CORRUPTION_SEEN` / `BACKUP_FAILED`) il passaggio **non parte e non segna niente**;
   - con `memories` vuota e un file `broken-*` sul disco il passaggio **non parte e non segna niente**;
   - con cassaforte che lancia eccezione in `AiMemoryBook.open`: nessuna scrittura, avviso esposto, lettura in sola lettura dai ricordi di Room (mai memoria vuota che copre quella vecchia).
4. **Dimentica persistente contro perdita cassaforte:** dimenticare un ricordo passato (`legacy-<id>`) o «Dimentica tutto» segna `memories.forgotten = true` in Room; aprendo una nuova cassaforte vuota e rifacendo il passaggio, il ricordo dimenticato **non torna**.
5. **Dopo-turno e card «Ho ricordato…» / «Vuoi che lo ricordi?»:**
   - mai dopo-turno su chat temporanea, schermo bloccato, turno privato, «Condividi» senza conferma, domanda di altra app (`fromExternalApp = true`), o letture esterne non sicure;
   - l'estrattore non manda mai richieste a pagamento su OpenRouter con «Solo modelli gratuiti» acceso e non scrive mai in `AiDiagnosticsLog`;
   - la card sopravvive a un riavvio (letta da `messages.memoryNoticesJson`) e «Annulla» dopo il riavvio annulla davvero il ricordo e aggiorna la card;
   - `OutcomeNotFound` (domanda scaduta) e `OutcomeRefused` (sembra una chiave) gestiti con esito visibile sia dalla card in chat sia da `FluidMemoryPage`.
6. **D4 = B:** un ricordo cancellato resta nello snapshot della conversazione già aperta in memoria e scompare dalla conversazione successiva / dopo chiusura.
7. **Ricerca nella memoria:** la ricerca scrive in `AiMemoryBook` seguendo «Ricorda da solo» (`autoSave = false` → `pending`, `autoSave = true` → salvato con avviso), rispettando esclusioni e prove.
8. **Revoche:** prove dedicate per «Dimentica l'app», «Togli i ricordi di quest'app» (`forgetFromApp`), «Revoca la fonte» (`forgetFromGrant`), e «Dimentica e non imparare più».
9. **UI:** `FluidMemoryPage` montata in `MemoryRoute` (in italiano) e pagina `RemindersRoute` separata raggiungibile.
10. **Suite completa verde:** tutti i test unitari di `:core-assistant`, `:feature-assistant`, `:app` (`--rerun`), più `:app:assembleDebug`, `:app:assembleProva` (R8) e `:app:processReleaseManifest` verdi tramite `gradle-slots`.

## Procedura di consegna

1. Scrivi prima le prove rosse e confermale rosse (o elenca con precisione i fallimenti pre-implementazione).
2. Implementa tutto con commit puliti e logici sul ramo `f12/3-memoria` (in italiano, col co-autore del tuo modello).
3. Esegui la suite completa via `gradle-slots`:
   `:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest --continue --max-workers=2`
4. Verifica i totali XML (0 falliti, 0 errori, 0 saltati) e `apksigner verify` su `debug` e `prova`.
5. Scrivi `docs/piano-4.0/F3-report.md` (commit, copertura punto per punto, conteggi test, eventuali difetti dell'engine, cosa resta da verificare sull'emulatore/dispositivo) e committalo.
6. Non fare push, non toccare `main` né altri worktree.
