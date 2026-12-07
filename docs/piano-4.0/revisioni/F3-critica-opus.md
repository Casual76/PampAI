# F12.pampai.3 «La memoria che funziona» — critica indipendente (Opus)

- **Worktree / ramo:** `D:\t3-worktrees\pampai\f12-3`, `f12/3-memoria`, HEAD `a94681a` (diff `934dad3..a94681a`, 49 file, +6684/−359).
- **Metodo:** letti `F3-brief.md` e `F3-report.md`, poi il codice vero (diff e file interi) di `MemoryMigrationStartupStep`, `MemoryVault`, `MemoryRepository`, `MemoryExtractorFactory`, `AssistantEngine`, `AriaTools`, `ResearchRunner`/`ResearchProfile`/`ResearchSources`, `ChatViewModel`/`ChatMessages`/`ConversationsRepository`/`MemoryNoticeCodec`, `MemoryRoute`/`MemoryViewModel`/`RemindersRoute`/`ProfileRoute`/`ProfileViewModel`/`PampaiRoot`, `DataStartup`/`StartupPage`/`DatabaseRecovery`, le prove nuove, e la parte di `engine-ai-memory` R32 che serve a capire le garanzie (`AiMemoryBook.importLegacy/importProfile/forget*/exclude/undo/answer/remember`, `AiMemoryExtractor`, `AiMemoryPolicy`). Nessun codice modificato, nessun Gradle rilanciato.

---

## Cosa regge (verificato)

- **Schema 7 → 8:** `AutoMigration(7, 8)` aggiunge solo `messages.memoryNoticesJson` (`DEFAULT NULL`) e `memories.forgotten` (`DEFAULT 0`); nessuna tabella legacy toccata. `Migration7To8Test` crea un v7 vero da `7.json` con albero di messaggi, allegato, riga `looksSecret`, `aria_profile`+`aria_evidence`+`aria_grants`+`aria_dependencies`+`aria_exclusions`, migra con `runMigrationsAndValidate(8)` e controlla i valori. Buono.
- **Cassaforte illeggibile all'apertura:** `MemoryVault.openLocked` cattura tutto, non scrive né cancella, espone `Unreadable`; `MemoryRepository` rifiuta ogni mutazione e ripiega su `memories WHERE forgotten = 0` (prompt senza `looksSecret`). `MemoryDefensesTest.unreadableVaultFallsBackReadOnlyNoWrites` lo prova con un deposito che conta le scritture.
- **Segni:** due chiavi distinte per archivio, scritte con `commit()` solo dopo l'import; crash a metà = `alreadyImported` al giro dopo, nessun doppione (le marche `room7:`/`aria:` vivono nella cassaforte).
- **`FreeOnlyGuard` sull'estrattore:** `freeOnly.wrap(clean)` controlla il modello effettivo **a ogni richiesta** (non solo alla costruzione), `openRouterFallbacks = emptyList()`; `freeOnlyBlocksPaidOpenRouterExtractor` conta zero chiamate sul filo. Il sink dei consumi azzera `providerMessage`/`failedGeneration`; nel codice nuovo non ci sono `Log.*` né `AiDiagnosticsLog`.
- **`AskInput(strictToolExecution = true)`** intatto (`AssistantEngine.kt:497`).
- **Card persistenti:** `appendMemoryNotices`/`updateMemoryNotice` in transazione con lettura-modifica-scrittura; messaggio cancellato nel frattempo = no-op; Annulla dopo riavvio funziona perché `UndoEntry` è nello stato cifrato del book.
- **Prove e APK:** 117 XML = 83 + 25 + 9 suite, **730/730**, 0 falliti/errori/saltati; timestamp 02:02–02:04 (ora italiana), dopo `21307f9` (01:54) e prima di `a94681a` (02:07), che aggiunge solo il report. `apksigner verify --verbose` (build-tools 37.0.0): `app-debug.apk` 121 608 048 B e `app-prova.apk` 17 541 660 B entrambi **Verifies**, schema v3, exit 0, costruiti alle 01:59 e alle 02:01. Coerente con il report.

---

## Rilievi

### G1 — Grave · Un errore di scrittura durante il passaggio blocca l'utente fuori dalle chat a ogni avvio

- **Dove:** `core-assistant/.../startup/MemoryMigrationStartupStep.kt:182` (`book.importLegacy`), `:249` (`book.importProfile`), più le letture DAO `:157`, `:194–227`; nessun `try` nel passo. `DataStartup.kt:294–295` lancia i passi `once = false` a ogni giro; `DataStartup.kt:311–320` trasforma qualunque `Throwable` in `DataStartupState.Failed`; `StartupPage.kt:65` → `StartupScreen.Failed` (niente chat; `PampaiSession.kt:116` → «Le conversazioni non sono pronte»).
- **Scenario:** la cassaforte **si apre** (la lettura riesce: `AiMemoryBook.open` ingoia anche il fallimento di scrittura di `maintain()`), ma la scrittura no: disco pieno, `VaultFile.write` che fallisce, `KeyStoreWriteLock` occupato, chiave che decifra ma non cifra, errore dell'indice in `commit`. `importLegacy` → `commit` → `store.write` lancia → il passo lancia → `DataStartup` fallisce → l'utente vede la pagina di errore al posto delle chat. «Riprova» rifà lo stesso giro e fallisce uguale, a ogni avvio, finché il disco o la chiave non tornano a posto. «Ricomincia con un archivio nuovo» non viene offerto (`freshStart` vale solo per il passo `database`). Il brief (§4, difesa 2) chiede proprio il contrario: «non fa fallire l'intero avvio dell'app… senza bloccare l'utente fuori dalle sue chat». La difesa copre solo il caso «`open` lancia», non «`open` riesce e la prima scrittura no». Nessuna prova lo esercita.
- **Correzione attesa:** in `migrateIfReady` avvolgere ciascun passaggio (A e B separati) in `try { … } catch (CancellationException) { throw } catch (Throwable) { …blockedReason = "write_failed"… }` senza segnare nulla e senza rilanciare; esporre lo stato all'utente (vedi P6). Aggiungere una prova con un `AiMemoryStore` che legge ma lancia su `write`, e controllare che `DataStartup.ensureStarted()` risponda `Ready` e che i segni restino a 0.

### G2 — Grave · `aria_profile` e `AiMemoryBook` divergono: un ricordo dimenticato o rifiutato continua a entrare nel prompt

PampAI ha ora **due fonti vive** degli stessi fatti. Il book entra nel prompt con `memory.prompt(question)`; `aria_profile` ci entra lo stesso, a ogni domanda che riguarda il profilo, tramite `turnPrivacy.promptBlock` (`AssistantEngine.kt:351`, unito al blocco memoria a `:421–422`). La sincronizzazione però copre solo una parte dei casi e funziona da una parte sola:

1. **La ricerca scrive due volte.** `ResearchRunner.kt:221` scrive in `aria_profile` (ACTIVE) e poi `:224`/`:328` propone lo stesso fatto al book con un id nuovo dell'engine (`newId()`), non `profile-<id>`.
   - Con `autoSave = false` il book lo mette «Da confermare», ma il fatto è **già attivo** in `aria_profile` e Aria lo usa subito: la promessa «non lo salva da solo» vale solo per la pagina.
   - Se l'utente risponde **No**, il book lo rifiuta ma `aria_profile` resta ACTIVE e il fatto continua a entrare nel prompt.
   - Se lo **dimentica** da «Cosa ricordo di te», `MemoryRepository.syncForgottenToRoom` (`MemoryRepository.kt:420–427`) riconosce solo `legacy-*` e `profile-*`: la riga resta ACTIVE e il fatto torna a ogni domanda pertinente.
   - Con **«Dimentica e non imparare più»** l'esclusione finisce solo nel book, non in `aria_exclusions`: la ricerca continua a imparare il campo in `aria_profile`, quindi nel prompt.
2. **`forget(id, exclude = true)` sincronizza un solo id** (`MemoryRepository.kt:241–247`). Nell'engine `book.forget` chiama `exclude()`, che toglie anche gli altri ricordi non-«detti» con la stessa chiave, compresi i `profile-*` migrati. Quelli restano ACTIVE in `aria_profile` e continuano a entrare nel prompt.
3. **Dalla pagina Profilo, nel verso opposto** (`ResearchProfile.kt:157–168`): «dimentica campo» mette FORGOTTEN in `aria_profile` ma sul book chiama `memory.exclude(...)`, non `forget`. `exclude` **non toglie i ricordi con origine «detto dall'utente»**: un `profile-*` USER_STATEMENT migrato, o il ricordo Manual creato da `ResearchProfile.correct` (`:137`), **resta nel book e nel prompt**. In più aggiunge un'esclusione permanente che l'utente non ha chiesto.
4. `forgetFromApp` toglie dal book anche i fatti «detti» che hanno prove dall'app, mentre `forgetProfileByApp` salta i `USER_STATEMENT`: ancora divergenza.

- **Scenario concreto:** la ricerca deduce «Scuola · voti: media buona in fisica» (INFERENCE). Con `autoSave = false` compare la card «Vuoi che lo ricordi?». Alessio tocca **No**. Alla domanda «come vado a scuola?» il planner chiede il profilo e `promptBlock` rimette il fatto nel prompt. Oppure, con `autoSave = true`, Alessio lo dimentica dalla pagina e il risultato è lo stesso.
- **Le prove non lo vedono:** `ResearchMemoryIntegrationTest` guarda solo `book.memories`/`book.pending`, mai `aria_profile`.
- **Correzione attesa:** decidere **una sola** fonte per il prompt, per esempio togliere `targetedProfile` quando la cassaforte è pronta, oppure filtrarlo con gli id/le chiavi vive del book. In alternativa sincronizzare in tutti e due i versi con il legame `id del book ↔ ProfileItem.id`, salvato nella proposta di ricerca (es. `AiMemoryEvidence`/`derivedBy` + mappa persistita) o usando `profile-<item.id>` come id. «No», «Dimentica» e «Non imparare più» sul book devono finire anche in `aria_profile`/`aria_exclusions`; «dimentica campo» del Profilo deve chiamare `forget` sui ricordi con quella chiave e non solo `exclude`. Servono prove che dopo ognuna di queste azioni il prompt (`streamPrompts`) non contenga più il fatto.

### M1 — Medio · D4 = B allargato: lo snapshot rimette nel prompt ricordi mai mostrati, comprese le fonti revocate

- **Dove:** `AssistantEngine.kt:1033–1073` (`resolveSessionMemory`), soprattutto `:1057–1063`.
- **Il problema:** `sessionBookSnapshot` è l'intero book letto all'apertura della conversazione (`listAiMemories()`). A ogni turno dopo, **qualunque** ricordo dello snapshot che condivide un token di 3+ lettere con la domanda entra nel prompt, anche se era già stato tolto dal book e anche se non era mai entrato prima in quella conversazione. D4 = B (brief §5: «mantieni lo snapshot **del blocco ricordi** di quella sessione») copre ciò che Aria aveva già visto, non tutto il book di allora. Peggio: lo snapshot fa passare anche le **revoche di consenso**:
  - `forgetFromGrant` (`ResearchSources.revoke`, `AUTHORIZATION_CHANGED`);
  - `forgetFromApp`, `setAppBlocked`;
  - `forgetAll`;
  - le esclusioni.

  Per una revoca dell'autorizzazione di una fonte non c'è ragione di aspettare la chiusura della chat.
- **Scenario:** la chat A è aperta. Alessio revoca ClasseViva in Profilo → Fonti. Nella chat A chiede «e in matematica?»: lo snapshot contiene «Scuola · voti …» (token «matematica» o «voti»), il ricordo non era mai stato mostrato in A, ed entra nel prompt dopo la revoca.
- **Correzione attesa:** come base della sessione tenere solo `sessionShownMemories` (ciò che è davvero entrato nel prompt), e togliere `sessionBookSnapshot` o usarlo solo per i fissati/sempre già mostrati. Filtrare a ogni turno lo snapshot con le revoche correnti (`forgetFromGrant`/app/esclusioni/`forgetAll`), oppure azzerare `memoryConversations` sulle revoche. Aggiungere una prova «revoca a chat aperta → il fatto sparisce subito».

### M2 — Medio · `memoria_elenco` manda al fornitore i ricordi che sembrano segreti

- **Dove:** `AriaTools.kt:185` (`ctx.memory.list()`), `MemoryRepository.kt:151–154` (`list()` filtra solo gli scaduti).
- **Il problema:** `importLegacy` fa entrare apposta nel book le righe `looksSecret` (es. «Il mio codice PIN di prova è 987654», la riga della prova 1), contando che «non vanno mai nel prompt» (`AiMemoryImport.secretLike`). `memoria_elenco` però le restituisce come risultato del tool, cioè al modello remoto. Il fallback (`fallbackPrompt`, `MemoryRepository.kt:397–403`) e D4 (`:1054`) filtrano `looksSecret`; questo strumento no. Prima di F3 la riga andava già nel prompt, ma F3 adotta la regola dell'engine e la buca proprio qui.
- **Correzione attesa:** in `MemoriaElencoTool` (o in `list()`) escludere `AiMemoryPolicy.looksSecret`, eventualmente con una riga «N ricordi nascosti perché sembrano dati sensibili: li vedi nella pagina». Aggiungere una prova con la riga PIN.

### M3 — Medio · Codice di produzione che riconosce MockK, e prove di privacy che passano su un ramo che in produzione non esiste

- **Dove:** `AssistantEngine.kt:1076–1095` (`readMemoryPrompt`, `readBookSnapshot`: `if (e::class.java.name == "io.mockk.MockKException") …`).
- **Il problema:** le prove esistenti (`OrdinaryTurnPrivacyTest.kt:214,435`, `ResearchAcceptanceTest.kt:350`, `MemoryClassificationIntegrationTest`) preparano solo `memory.promptBlock()`. Con memoria permessa, la produzione chiama `memory.prompt(question)` e `listAiMemories()`: nei test lanciano `MockKException`, il codice la riconosce per nome di classe e ripiega su `promptBlock()`. Il percorso che queste prove coprono quindi **non esiste in produzione**, e il codice dell'app contiene un ramo legato al nome di una libreria di test.
- **Correzione attesa:** togliere i due rami MockK; aggiornare i mock (`coEvery { memory.prompt(any(), any(), any()) } returns AiMemoryPrompt(...)`, `coEvery { memory.listAiMemories() } returns …`), o meglio usare un `MemoryRepository` vero su cassaforte in memoria.

### M4 — Medio · Revoca con cassaforte illeggibile = revoca persa per sempre

- **Dove:** `ResearchSources.kt:174–183` (`forgetGrantInMemory` ingoia l'errore), `MemoryRepository.kt:272–290` (`forgetFromApp`/`forgetFromGrant` tornano 0 senza fare niente se il book non c'è; con `forgetFromApp` salta anche `forgetProfileByApp`).
- **Scenario:** la cassaforte è illeggibile (proprio la condizione che il brief vuole difendere). Alessio revoca la fonte ClasseViva: `aria_*` si aggiorna, il book no, e non resta nessuna traccia da riapplicare. Dopo «Riprova ad aprire» (o un riavvio con la chiave tornata buona) il book è di nuovo `Ready` con i fatti dedotti da quella fonte, che rientrano nel prompt.
- **Correzione attesa:** tenere una coda persistente di revoche (grant/app/forgetAll) da riapplicare in `migrateIfReady()`/`retryOpen()` appena il book è pronto, oppure riconciliare a ogni apertura il book con `aria_grants` revocati. Aggiungere la prova relativa.

### M5 — Medio · «Chiarisci esclusioni» si può fare solo cancellando l'esclusione

- **Dove:** `ProfileRoute.kt:41–52` (banner «Passaggio del profilo in attesa» → pagina Esclusioni) e `:175` (l'unica azione è «Consenti di apprendere di nuovo?» → `reenable`, che **elimina** l'esclusione); `ResearchProfile.reenable` → `migrateIfReady()`.
- **Il problema:** per far passare il profilo l'utente deve rinunciare alla protezione che aveva scelto. Non c'è un modo per «chiarire» un'esclusione `unmapped`, cioè associarla a un campo o a una fonte, o tenerla come esclusione larga. Il testo del banner («finché non le rivedi») fa pensare a una revisione, non a una rinuncia.
- **Correzione attesa:** un'azione «Tienila» che la trasforma in un'esclusione mappata (es. per fonte: `grantId` se noto, altrimenti un'esclusione per app/area), con `migrateIfReady()` subito dopo; oppure, d'accordo con Alessio, far passare il profilo trattando l'`unmapped` come «escludi tutto ciò che è dedotto» e lasciare la rinuncia come scelta esplicita.

### Piccoli

- **P1 · Il conto «esatto» non può mai fallire.** `MemoryMigrationStartupStep.kt:183–184` e `:250–251`: in `importLegacy`/`importProfile` ogni riga finisce per costruzione in un solo contatore, quindi `accounted == rows.size` è sempre vero. Le uniche protezioni vere sono l'eccezione di `commit` (vedi G1) e la lettura completa da Room. Non è un errore, ma il report lo presenta come una difesa. Correzione: dirlo nel report e verificare invece `book.memories` contro gli id attesi (`legacy-<id>` presenti o contati come duplicati/vuoti).
- **P2 · La difesa «archivio sospetto» è più debole del dichiarato.**
  - `MemoryMigrationStartupStep.kt:158–161`: `recovery.history.value` torna `null` appena l'utente chiude il banner (`DatabaseRecovery.dismissHistory`), quindi RESET/KEPT_IN_PLACE contano solo finché il banner è aperto.
  - Dalla `.1a` (`094121e`) PampAI non crea più file `*.broken-*`, e lo stato vero degli archivi messi da parte è `readArchiveState(dir).setAside`, che il passo non legge.
  - Con i segni per archivio l'impatto è contenuto, ma la difesa così com'è dipende da un banner e da un nome di file storico. Correzione: usare `readArchiveState(dir).setAside.isNotEmpty()` e la storia dal file di stato, non lo `StateFlow` che si può chiudere.
- **P3 · `ricorda`/`dimentica` non guardano `fromExternalApp`.** `AriaTools.kt:54–60`: il report (§5, «`ricorda`: rispetta … `fromExternalApp`») dice il falso. Oggi `fromExternalApp` non viene mai messo a `true` in produzione (unico `AssistantRequest` esterno: nessuno; arriverà con `.4a1`), quindi il difetto è latente. Correzione: rifiutare `ricorda` e `dimentica` con `ctx.fromExternalApp` (PA-21: «i ricordi che nascono da un'app arrivano solo come proposte col protocollo»), aggiungere la prova e correggere il report.
- **P4 · `previousAnswer` di un turno privato o con letture esterne va all'estrattore.** `AssistantEngine.kt:370`: si controllano solo le letture del turno attuale (`:550`), mentre all'estrattore va l'inizio della risposta precedente (fino a 280 caratteri), che può essere il riassunto di notifiche o pagine lette o di dati del profilo (turno privato). Il modello non può ricavarne fatti (`grounded` su `userText`), ma il testo esce lo stesso. Correzione: `previousAnswer = null` se il run precedente è `"private"` o ha tracce esterne/app.
- **P5 · «Condividi» si appoggia a un flag volatile.** `ChatViewModel.kt:211` (`shareNext`):
  - non sopravvive alla morte del processo con la bozza ripristinata;
  - si azzera dopo `send()`, quindi una domanda condivisa che torna nel campo (Ferma / coda rilasciata) e viene rimandata in una conversazione nuova parte come `"app"` e attiva il dopo-turno.

  Correzione: legare la provenienza alla bozza (es. `draftSource` salvato con la bozza) e non a un booleano del ViewModel.
- **P6 · Il blocco del passaggio non si vede.** `MemoryMigrationStatus.blockedReason` (avviso di recupero aperto, archivio sospetto, cassaforte illeggibile) non arriva a nessuna UI. Con l'avviso aperto in `DatabaseRecovery` la cassaforte è `Ready` ma vuota, e «Cosa ricordo di te» mostra una memoria vuota mentre i ricordi sono ancora in Room. Correzione: mostrare in «Cosa ricordo di te» un avviso «I ricordi di prima non sono ancora passati: …» con lo stato.
- **P7 · Le card in chat si disallineano.** `ChatViewModel.kt:294` sincronizza solo con `book.notices` (in memoria, si perde al riavvio). Dopo un riavvio:
  - una domanda già risposta dalla pagina mostra ancora «Ricorda / No», e un tocco dice «Questa proposta è scaduta» (in realtà è già stata risposta);
  - una card «Ho ricordato …» di un ricordo poi dimenticato mostra ancora «Annulla» e il testo.

  Correzione: sincronizzare anche con `observePending()`/`observeMemories()` (id del ricordo assente → `undone`), e su `forgetAll` marcare le card.
- **P8 · `correct` non aggiorna Room.** `MemoryRepository.kt:203–207`: correggere un `legacy-<id>` lascia il testo vecchio in `memories`, quindi in sola lettura (o se la cassaforte si perde) torna il testo sbagliato. Correzione: aggiornare `memories.text` per gli id `legacy-*`.
- **P9 · `PackageManager` sul filo principale.** `MemoryViewModel.appLabel` → `ProfileFieldLabels.appLabel` (`getApplicationInfo` + `getApplicationLabel`, che può leggere le risorse dell'APK) è chiamato da `FluidMemoryPage` durante la composizione, per ogni riga e a ogni ricomposizione. Correzione: precalcolare le etichette su IO nel ViewModel (mappa in uno `StateFlow`).
- **P10 · Le prove negative sul dopo-turno aspettano a tempo.** `MemoryAfterTurnAndD4Test.kt:371,382`: «zero estrazioni» si verifica dopo un `delay(150L)` su un lavoro asincrono in `runtime.scope` (IO); su una macchina lenta può passare per caso. Le 6 guardie sono in un'unica prova con un'unica asserzione finale. Correzione: aspettare la fine dei figli di `runtime.scope` (o iniettare un dispatcher di prova) e una prova per guardia.
- **P11 · In sola lettura la pagina mostra i bottoni attivi.** `MemoryRoute.kt` passa le stesse `FluidMemoryActions`: ogni tocco risponde «sola lettura», ma la pagina sembra modificabile (e c'è un `statusBarsPadding` doppio sopra `FluidMemoryPage`). Correzione: azioni no-op nascoste o disabilitate se l'API di `FluidMemoryPage` lo permette.
- **P12 · Doppio fatto nel prompt.** Con un profilo migrato, lo stesso fatto può entrare due volte: come `profile-<id>` dal book e come `targetedProfile` da `aria_profile`. Si risolve con G2.

---

## Risposte puntuali alle domande del mandato

1. **Schema/migrazione:** a posto (vedi «Cosa regge»).
2. **Difese:**
   - Stop su avviso di `DatabaseRecovery`: sì.
   - Stop su `memories` vuota + archivio messo da parte: sì, ma fragile (P2).
   - `open` che lancia: sì, coerente ovunque, «Riprova ad aprire» rilancia il passaggio.
   - `open` che riesce e scrittura che fallisce: **no, blocca le chat (G1)**.
   - `unmapped`: blocca solo il profilo, ma si sblocca solo eliminando l'esclusione (M5).
   - Conto: tautologico (P1).
   - Crash a metà e «Ricomincia»: reggono.
   - «Dimentica»: corretto su `legacy-*` e `forgetAll`, **non coerente su `aria_profile`** (G2).
3. **Dopo-turno:**
   - le 7 guardie ci sono in chat, overlay e condivisione; `fromExternalApp` non è mai acceso in produzione (P3); rigenera e modifica passano dallo stesso `execute`; i comandi rapidi e la ricerca escono prima, senza dopo-turno;
   - `FreeOnlyGuard`: sì; nessun testo in `UsageRepository`, `AiDiagnosticsLog` o `Log.*` dal sottosistema (ma un'eccezione del passo di avvio finisce in `Log.w` di `DataStartup`, vedi G1);
   - D4 = B troppo largo (M1);
   - `strictToolExecution` intatto.
4. **Card:** persistenza e Annulla dopo riavvio a posto; `OutcomeNotFound`/`OutcomeRefused` gestiti; disallineamenti dopo riavvio (P7); corsa con cancellazione = no-op sicuro.
5. **Ricerca e revoche:** `autoSave`, esclusioni del book e `forgetFromGrant` rispettati **solo lato book**; doppia scrittura e divergenza con `aria_profile` (G2), revoche perse con cassaforte illeggibile (M4).
6. **UI:** `FluidMemoryPage` in italiano con le 11 azioni; Promemoria separata e raggiungibile da cassetto, impostazioni, profilo e chip `[[promemoria]]`; `PackageManager` sul filo principale (P9).
7. **XML/APK:** confermati (117 XML, 730/730, firme v3 valide, tempi coerenti).

---

## Verdetto

**NON SI UNISCE.**

Due rilievi **gravi** bloccano il ramo:

- **G1:** una scrittura fallita durante il passaggio trasforma il passo dell'avvio dei dati in un blocco permanente delle chat, il contrario esatto della difesa 2 del brief.
- **G2:** la «memoria unica» non è unica. `aria_profile` continua ad alimentare il prompt in parallelo, quindi «No», «Dimentica» e «Non imparare più» sui fatti della ricerca (e «dimentica campo» dal Profilo sui fatti «detti») non impediscono ad Aria di continuare a usarli.

Servono anche i **medi** M1–M5 (D4 troppo largo con le revoche, segreti in `memoria_elenco`, rami MockK in produzione, revoche perse con cassaforte illeggibile, chiarimento `unmapped` che si fa solo rinunciando all'esclusione). Ognuno con la sua prova rossa e poi verde, prima di un nuovo giro.
