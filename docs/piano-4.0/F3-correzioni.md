# F12.pampai.3 — Piano di correzioni (C1–C14)

Consolidamento delle due critiche indipendenti su `a94681a`:
- `docs/piano-4.0/revisioni/F3-critica-sol.md` (Sol xhigh: 6 Gravi, 6 Medi, 1 Piccolo)
- `docs/piano-4.0/revisioni/F3-critica-opus.md` (Opus high: 2 Gravi, 5 Medi, 12 Piccoli)

Leggi entrambi i rapporti e `docs/piano-4.0/brief-comune.md`. Lavora SOLO nel worktree `D:\t3-worktrees\pampai\f12-3` sul ramo `f12/3-memoria`. Non toccare mai `engine/`, `main` o altri worktree; non stampare `local.properties`; tutte le build solo via `gradle-slots` da dentro `D:\t3-worktrees\pampai\f12-3`. Nomi dei test Robolectric brevi (< 50 caratteri).

**Procedura obbligatoria:**
1. Scrivi prima le prove rosse che riproducono i difetti C1–C14 su `a94681a` e confermale rosse.
2. Applica le correzioni C1–C14 con commit puliti e logici sul ramo `f12/3-memoria`.
3. Gira la suite completa via `gradle-slots`:
   `:core-assistant:testDebugUnitTest --rerun :feature-assistant:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest --continue --max-workers=2`
4. Verifica tutti gli XML (0 falliti, 0 errori, 0 saltati) e `apksigner verify --verbose` su `debug` e `prova`.
5. Scrivi e committa `docs/piano-4.0/F3-correzioni-report.md` (tabella C1–C14 con prova rossa → correzione → prova verde, conteggi XML, impronte APK).

---

## Le 14 correzioni obbligatorie

### C1 · Scrittura fallita in `MemoryMigrationStartupStep` non deve bloccare le chat (Opus G1)
- In `MemoryMigrationStartupStep.migrateIfReady`, avvolgi ciascun passaggio (A `memories`, B `aria_profile`, e le letture/scritture di supporto) in `try { … } catch (e: CancellationException) { throw e } catch (e: Throwable) { … }` impostando `blockedReason = "write_failed"` (o analogo) senza segnare alcun `7` e senza rilanciare l'eccezione a `DataStartup`.
- In questo modo, se `AiMemoryBook.open` riesce ma `store.write` fallisce (disco pieno, errore cifratura/lock), `DataStartup` completa `Ready`, l'utente entra nelle sue chat, la memoria resta coerente (o in avviso sola lettura) e il passaggio si ritenta al giro successivo.
- **Prova:** `AiMemoryStore` che legge ma lancia `IOException` su `write` → `DataStartup.ensureStarted()` restituisce `DataStartupState.Ready`, i segni restano non scritti, `blockedReason` esposto.

### C2 · Unica autorità per i fatti della ricerca e sincronizzazione bidirezionale (Sol G3 + Opus G2 + Opus P12)
- Elimina la divergenza fra `aria_profile` e `AiMemoryBook`:
  1. **Niente attivazione prematura in `aria_profile`:** in `ResearchRunner.kt`, quando la cassaforte è pronta, i fatti prodotti dalla sintesi non devono diventare `ACTIVE` in `aria_profile` prima che l'utente li confermi nel book! Pubblica **solo** i `ProfileWrite` effettivamente validi/ammessi (rispettando le stesse regole di `DurableFoundation`: esclusioni, non sovrascrivere `USER_STATEMENT` utente, limiti, prove valide) verso `AiMemoryBook` (seguendo `autoSave`: con `autoSave = false` restano SOLO `pending` «Da confermare», mai usabili nel prompt né in `ResearchProfile.retrieve`!). Se un fatto è accettato (`autoSave = true` o `answer(accept = true)`), o rifiutato (`answer(accept = false)`), o annullato (`undo`), o dimenticato (`forget`/`forgetAndExclude`), o escluso (`exclude`), il legame durevole con `aria_profile` / `aria_exclusions` deve mantenere l'unica verità.
  2. **Una sola fonte nel prompt (`AssistantEngine.kt` / `ResearchForeground.kt`):** quando la cassaforte è pronta, il prompt non deve reinserire da `aria_profile` (`targetedProfile`) fatti rifiutati, in attesa (`pending`), dimenticati, annullati, esclusi o già inclusi dal book (niente doppio fatto nel prompt, Opus P12!). E `ResearchProfile.retrieve` non deve mai restituire fatti ancora `pending`, rifiutati con «No», annullati con «Annulla», dimenticati o esclusi nel book!
  3. **Sincronizzazione completa in entrambe le direzioni:**
     - Da Memoria → Profilo: «No», «Annulla», «Dimentica», «Dimentica e non imparare più» su un fatto nato dalla ricerca (anche con id generato dal book, non solo `profile-<id>` — usa metadati durevoli `evidence`/chiave/mappa) aggiornano coerentemente anche `aria_profile` e `aria_exclusions`.
     - Da Profilo → Memoria: `ResearchProfile.forget(field, …)` dimentica nel book **anche** i ricordi `OriginStatement` con quella chiave (non solo `book.exclude`, che lascia vivi gli `USER_STATEMENT`!), senza aggiungere un'esclusione indesiderata se l'utente ha chiesto solo di dimenticare; `ResearchProfile.correct` verifica prima che il book sia scrivibile/accetti il contenuto (`!looksSecret`, non `Unreadable`) prima di mutare Room, restituendo l'esito esplicito.
- **Prove:** dopo ricerca con `autoSave = false` (pending), dopo «No», dopo «Annulla», dopo «Dimentica», dopo «Dimentica e non imparare più», e dopo «dimentica campo» su `USER_STATEMENT` dal Profilo, verificare sia `ResearchProfile.retrieve` sia il prompt reale (`AssistantEngine`) — il fatto NON compare mai!

### C3 · Revoche sicure, gara pubblicazione/revoca, privacy su fatti di ricerca e D4 = B stretto (Sol G4 + Opus M4 + Opus M1)
- **Gara revoca ↔ pubblicazione ricerca:** proteggi `publishResearchToMemory` e `ResearchSources.revoke` con controllo della generazione/validità del `SourceGrant` e `ResearchAcceptance` al momento della scrittura nel book (sotto lock condiviso o verifica atomica): se la fonte è stata revocata tra il commit della sintesi e la chiamata al book, la pubblicazione viene scartata e nulla entra nel book (né `memories` né `pending`).
- **Fatti di ricerca nel prompt generico e `TurnPrivacy`:** ogni ricordo con `evidence` (fatto di ricerca) letto da `memory.prompt(question)` deve verificare che tutti i `grant` delle sue prove siano ancora attivi/autorizzati, partecipare ai controlli di `TurnPrivacy` / invalidazione prima dell'invio HTTP, ed essere scartato se la fonte viene revocata tra costruzione prompt e invio.
- **Coda durevole delle revoche pendenti (Opus M4 + Sol G4):** se la cassaforte è `Unreadable` quando avviene una revoca (`forgetFromGrant`, `forgetFromApp`, `setAppBlocked`, `forgetAll`), registra la revoca in una coda persistente su disco (scrittura atomica). Appena la cassaforte torna leggibile (`open`/`retryOpen`), applica **tutte** le revoche pendenti **prima** di esporre lo stato `Ready` o servire letture!
- **D4 = B stretto (Opus M1):** rimuovi `sessionBookSnapshot` (che rimetteva in gioco ricordi mai mostrati in chat, persino da fonti revocate). Nella sessione aperta della conversazione conserva solo `sessionShownMemories` (i ricordi effettivamente già entrati in un prompt di quella conversazione) e **filtra sempre fuori** qualsiasi ricordo proveniente da una fonte revocata (`forgetFromGrant`), app revocata (`forgetFromApp`), o dopo `forgetAll` / esclusione! D4 = B vale solo per la cancellazione manuale di un ricordo personale già visto nella conversazione aperta, mai per una revoca di fonte o app.
- **Prove:** (1) barriera deterministica tra commit sintesi e `publishResearchToMemory` con `revoke` in mezzo; (2) revoca fonte tra selezione prompt e invio HTTP; (3) revoca durante cassaforte `Unreadable` seguita da `retryOpen` → fatti spariti prima che la UI/chat li veda; (4) revoca fonte a chat aperta → fatto sparisce subito dal turno successivo nella stessa chat.

### C4 · Segreti (`looksSecret`) mai verso alcun modello (Sol G1 + Opus M2)
- In `MemoriaElencoTool` (`AriaTools.kt`) escludi sempre i ricordi per cui `AiMemoryPolicy.looksSecret(it.text)` è vero (se ce ne sono, aggiungi una nota sintetica senza contenuti tipo `«N ricordi nascosti perché sembrano dati sensibili: li vedi nella pagina Memoria»`). La pagina locale «Cosa ricordo di te» continua a mostrarli all'utente.
- Aggiungi una difesa esplicita sull'estrattore (`MemoryExtractorFactory`) e una prova con `importLegacy` vero di una riga `looksSecret` (es. «PIN della bicicletta di prova 987654») seguita da una domanda pertinente («Uso la bicicletta ogni giorno»): verifica ispezionando il payload effettivamente inviato al `ChatProvider` dell'estrattore **e** l'output di `memoria_elenco` che la sentinella NON esca mai!

### C5 · Identità della cassaforte, archivio sospetto e riapertura senza buchi (Sol G5 + Sol M11 + Opus P1 + Opus P2 + Opus P6)
- **Ordine sicuro in `MemoryMigrationStartupStep`:** controlla avvisi `DatabaseRecovery`, `readArchiveState(dir).setAside`, file `broken-*` e stato persistente di recupero **PRIMA** di chiamare `MemoryVault.ensureOpen()` (così su archivio sospetto `AiMemoryBook.open` / `maintain()` non parte nemmeno!).
- **Stato durevole dell'archivio sospetto (Opus P2 + Sol G5):** non dipendere solo dallo `StateFlow` richiudibile `recovery.history.value`: leggi lo stato persistente su disco di `DatabaseRecovery` **e** `readArchiveState(dir).setAside.isNotEmpty()` (compreso `FRESH_START` con `setAside` quando `memories` è vuota: non scrivere `7` con 0 = 0 su un archivio appena ripartito se c'è un archivio messo da parte!).
- **Identità cassaforte ↔ archivio (Sol G5):**
  - lega il book/sezione della cassaforte all'identità dell'archivio in uso (es. `ai-memory` per l'archivio predefinito `pampai.db`, e `ai-memory-<archivio>` per un archivio nuovo dopo «Ricomincia», così ID coincidenti `legacy-1` di due archivi non collidono mai!);
  - rileva la perdita separata della cassaforte: salva un'impronta/generazione della cassaforte (o verifica se la cassaforte è vuota/nuova mentre `memories` ha righe `forgotten = 0` e le prefs avevano `= 7` — in quel caso rifà l'import di `memories WHERE forgotten = 0` con le stesse preferenze intatte, senza nascondere i ricordi non dimenticati!).
- **Riapertura atomica (`retryOpen`, Sol M11):** in `MemoryVault.retryOpen()`, mantieni lo stato non-`Ready` (o il fallback sola lettura) finché riconciliazione revoche pendenti + `migrateIfReady()` non sono completate, poi pubblica `Ready` solo a stato coerente.
- **Verifica reale del passaggio (Opus P1):** oltre al conto, verifica che gli ID attesi (non vuoti e non duplicati) siano effettivamente presenti in `book.memories`.
- **Visibilità UI (Opus P6):** esponi `MemoryMigrationStatus.blockedReason` in `MemoryRoute` con un banner chiaro («I ricordi di prima non sono ancora passati: …») quando il passaggio è fermo per avviso di recupero, archivio sospetto o scrittura fallita.
- **Prove:** (1) perdita separata della cassaforte con le *stesse* prefs `= 7` intatte → i ricordi non dimenticati tornano, quelli dimenticati (`forgotten = 1`) no; (2) `FRESH_START` con `setAside` e `memories` vuota non segna `7` e non chiama `open`/`maintain`; (3) banner `RESET` chiuso dall'utente (`dismissHistory`) continua a bloccare su `memories` vuota; (4) cambio archivio con ID coincidenti `legacy-1`; (5) `retryOpen` non espone mai book vuoto prima della riconciliazione.

### C6 · Durabilità di «Dimentica» e `correct` tra cassaforte e Room (Sol G6 + Opus P8)
- **Nessuna resurrezione su crash/interruzione fra book e Room:**
  - registra prima l'intento / marca Room (`memories.forgotten = 1` / `aria_profile` `FORGOTTEN`) o scrivi nella coda durevole di riconciliazione **prima** di cancellare dal book, e riconcilia all'apertura prima di leggere o importare;
  - in `forget(id)`: anche se `id` è già assente dal book (riprova dopo crash), se `id` è `legacy-<id>` o presente nella mappa/intento, sincronizza comunque `memories.forgotten = 1` in Room;
  - in `forgetAndExclude(id)` / `exclude`: cattura gli ID/testi presenti nel book **prima** dell'operazione e confrontali con quelli **dopo** per marcare in Room **tutti** i ricordi rimossi (non solo l'`id` richiesto!);
  - **deduplicazione `importLegacy`:** quando si dimentica un ricordo, marca `memories.forgotten = 1` in Room per tutte le righe con lo stesso testo normalizzato (oltre che per l'ID `legacy-<id>`), così una riga deduplicata in import non risorge mai dopo la cancellazione del superstite!
  - **`correct(id, text)` (Opus P8):** per un `legacy-<id>`, aggiorna anche `memories.text` su Room così in sola lettura o dopo recupero non torna il testo vecchio.
- **Prove:** interruzione/eccezione simulata fra book e Room su `forget` e `forgetAll` seguita da riprova/riapertura; `forgetAndExclude` con più `legacy-*`/`profile-*` sulla stessa chiave; due righe Room deduplicate con stesso testo poi cancellate; `correct` su `legacy-<id>` verificato su Room.

### C7 · `previousAnswer` sicura nell'estrattore dopo-turno (Sol G2 + Opus P4)
- In `AssistantEngine.kt`, passa `previousAnswer` all'estrattore **solo** se il turno precedente sul ramo corrente ha provenienza verificata sicura: run non `"private"`, nessuna traccia di letture esterne/app (`EXTERNAL_READERS` o `app != null`), nessun allegato nel turno precedente, e conversazione non da `share` non confermato. In qualsiasi caso dubbio (incluso replay da Room senza run verificabile), passa `previousAnswer = null`!
- **Prova:** turno 1 legge una notifica/pagina con testo sentinella e lo cita all'inizio della risposta; turno 2 contiene un fatto personale senza strumenti (sia in memoria sullo stesso ramo sia dopo replay da Room) → nel payload dell'estrattore del turno 2 la sentinella NON compare mai!

### C8 · Dopo-turno cancellato su eliminazione, modifica, rigenerazione o cambio ramo (Sol M7)
- Traccia per `(conversationId, messageId)` il `Job` di dopo-turno in corso; cancellalo immediatamente quando la conversazione o il messaggio vengono eliminati, modificati, rigenerati o quando l'utente cambia ramo/foglia attiva (`setActiveLeaf`, `deleteConversation`, `editAndResend`, `regenerate`).
- **Prima** di committare le proposte nel book (`remember` / `afterTurn` commit), verifica in modo atomico/sincrono con Room che il messaggio `messageId` esista ancora **e** appartenga ancora al ramo attivo della conversazione; se è stato eliminato o abbandonato, scarta le proposte senza scrivere nulla nel book!
- Inoltre, rendi atomico/recuperabile il collegamento tra il commit del book e `appendMemoryNotices`: se il processo si interrompe tra i due, gli avvisi non vanno persi o orfani (es. persistendo l'id del messaggio target nel record o riconciliando).
- **Prova deterministica:** estrattore sospeso con `CompletableDeferred`; durante la sospensione si testa (a) eliminazione chat, (b) modifica/rigenera, (c) cambio ramo; allo sblocco, zero scritture nel book e zero card sul ramo vecchio.

### C9 · D4 = B libero da gare (stream + chiusura + turno privato/ricerca + overlay) (Sol M8)
- Separa `sessionMemories` (lo snapshot D4 = B, vedi anche C3) dalla cache di replay `memoryConversations` e associalo a una **generazione di sessione** (`sessionGeneration`) per `conversationId`.
- `closeConversation(id)` incrementa la generazione e rimuove lo snapshot di quella generazione: un turno in streaming partito con una generazione precedente **non** può mai riscrivere lo snapshot di una chat già chiusa!
- Un turno privato o una ricerca nella stessa chat aperta non deve buttare lo snapshot D4 = B della chat (invalida solo la cache di replay `memoryConversations`, lasciando coerente lo snapshot filtrato dalle revoche).
- Collega `closeConversation` anche alla chiusura / cambio conversazione dell'overlay (`SessionController.kt`).
- **Prove:** (1) cambio chat A → B durante streaming di A, poi riapertura di A → nessun ricordo cancellato; (2) turno privato/ricerca in chat aperta A non azzera in anticipo lo snapshot di un ricordo personale cancellato; (3) chiusura sessione overlay chiude lo snapshot.

### C10 · Card in chat sempre allineate allo stato durevole dopo riavvio (Sol M9 + Opus P7)
- In `ChatViewModel.kt`, sincronizza le card lette da `messages.memoryNoticesJson` **anche** contro `observePending()` e `observeMemories()` (oltre a `observeNotices()`):
  - una card `KindAsk` (`asking == true`) il cui `noticeId` non è più in `pending` (dopo che il book è `Ready`) viene mostrata chiusa/stale (senza bottoni «Ricorda / No»), preservando gli esiti terminali già salvati (`undone`, `declined`, `KindSaved`, `KindUpdated`);
  - una card `KindSaved` / `KindUpdated` il cui `memoryId` non è più presente in `memories` (es. dimenticato dalla pagina Memoria o `forgetAll`) viene mostrata con `undone = true` / `canUndo = false` (senza bottone «Annulla»);
  - se l'utente risponde o dimentica dalla pagina Memoria, aggiorna/sincronizza lo stato così anche dopo riavvio la chat è fedele.
- **Prova:** genera proposta in chat → rispondi «No» (e separatamente dimentica un ricordo) da `MemoryViewModel` → riapri il book (simulando riavvio, `book.notices` vuoto!) → verifica in `ChatViewModel` che la card in chat non offra più «Ricorda / No» né «Annulla».

### C11 · Guardie uniformi su tutti gli ingressi, tool, voice e lockscreen + prove deterministiche (Sol M10 + Opus P3 + Opus P5 + Opus P10)
- **Lista unificata di lettori esterni/sensibili:** condividi una sola sorgente di verità tra `AriaTools` (`RicordaTool`) e `AssistantEngine` (`hasExternalReads`) che includa tutti gli strumenti di lettura non generati dall'utente (inclusi `contatto_dettaglio`, `contatti_cerca`, `promemoria_elenco`, `calendario_*`, `notifiche_recenti`, `eventi_calendario`, `cerca_web`, `leggi_pagina`, `wikipedia`, `definizione`, `schermo_*`, `traduci_schermo`, e ogni tool con `app != null`).
- **`fromExternalApp` in `AriaTools` (Opus P3 + Sol M10):** rifiuta esplicitamente `ricorda` e `dimentica` quando `ctx.fromExternalApp == true` (PA-21), con test dedicato (e correggi il report!).
- **Provenienza «Condividi» legata alla bozza (Opus P5 + Sol M10):** sostituisci il booleano volatile `shareNext` in `ChatViewModel` con la provenienza associata alla bozza (conservata su invio vocale `startVoice`, su rilascio coda / «Ferma», e su salvataggio/ripristino bozza). Gestisci in modo pulito anche i turni successivi nella conversazione (la guardia «Condividi senza conferma» protegge il turno condiviso non confermato, non blocca per errore i turni espliciti successivi scritti dall'utente, mentre il turno condiviso senza conferma resta sempre bloccato!).
- **Lockscreen ricontrollato al dispatch asincrono:** prima di chiamare l'estrattore in background, ricontrolla lo stato di blocco schermo (`isDeviceLocked()` / `locked`).
- **Prove deterministiche (Opus P10 + Sol):** elimina i `delay(150L)` da `MemoryAfterTurnAndD4Test`; usa attesa deterministica sui job di dopo-turno, verifica `Done` per ogni guardia, e aggiungi una prova dedicata per ciascuna guardia (incluse `contatto_dettaglio`, `promemoria_elenco`, voice da bozza condivisa, `fromExternalApp` su `ricorda`/`dimentica`, e lockscreen al dispatch).

### C12 · Esclusioni bidirezionali, chiarimento `unmapped` senza rinuncia e revoca app/ricerca (Sol M12 + Opus M5)
- **Esclusioni bidirezionali:** `MemoryRepository.includeExclusion` rimuove la corrispettiva esclusione anche da `aria_exclusions`; `ResearchProfile.reenable` rimuove anche da `book.include(...)`.
- **Chiarimento `unmapped` senza rinunciare alla protezione (Opus M5):** in `ProfileRoute.kt` (`ExclusionsScreen`) e `ProfileViewModel` / `ResearchProfile`, per un'esclusione `unmapped` offri due azioni esplicite:
  1. **«Mantieni l'esclusione»** (la trasforma in un'esclusione mappata concreta — per `grantId` se noto, oppure per app/campo/esclusione ampia sull'apprendimento automatico — togliendo il flag `unmapped` e rilanciando `migrateIfReady()` così il profilo passa **senza** rinunciare alla protezione!);
  2. **«Consenti di apprendere di nuovo»** (rimozione esplicita, come oggi).
- **Blocco app vs revoca ricerca:** chiarisci la distinzione e assicurati che «Dimentica l'app» (e l'azione dedicata) tolga sia i ricordi (`forgetFromApp`) sia il permesso di proporre (`setAppBlocked`) e, dove richiesto, non lasci la stessa fonte di ricerca riproporre di nascosto.
- **Prove:** (1) `includeExclusion` su esclusione migrata + secondo giro di avvio → non torna; (2) chiarimento `unmapped` con «Mantieni l'esclusione» → l'esclusione resta attiva, `unmapped == 0`, il profilo migra; (3) blocco app vs revoca fonte di ricerca.

### C13 · Via `io.mockk.MockKException` dal codice di produzione (Opus M3)
- Rimuovi entrambi i rami `if (e::class.java.name == "io.mockk.MockKException")` da `AssistantEngine.kt` (`readMemoryPrompt` e `readBookSnapshot`).
- Aggiorna le fixture di `OrdinaryTurnPrivacyTest`, `ResearchAcceptanceTest`, `MemoryClassificationIntegrationTest` (e qualsiasi altro test che mockava solo `promptBlock()`) così configurano `memory.prompt(...)` / `listAiMemories()` o usano un `MemoryRepository` vero su store in memoria!

### C14 · `PackageManager` fuori dalla composizione e pulizia UI sola lettura (Sol P13 + Opus P9 + Opus P11)
- In `MemoryViewModel`, precalcola/cachea su `Dispatchers.IO` le etichette delle app (`appLabels: StateFlow<Map<String, String>>`) per tutti i pacchetti presenti in memorie/pending/esclusioni/bloccate, e passa a `FluidMemoryPage` una semplice lookup in memoria (zero `PackageManager` sul filo principale!).
- In `MemoryRoute`, elimina il doppio `statusBarsPadding` del banner sola lettura e rendi chiaro all'utente (con banner + azioni bloccate in modo pulito) quando la cassaforte è in sola lettura o quando il passaggio è in attesa (`blockedReason`, C5).
