# F12.pampai.3 · Correzioni finali (giro 2 — R1–R12)

Questo documento consolida tutti i rilievi residui emersi dalle due verifiche indipendenti del codice ([F3-verifica-sol.md](revisioni/F3-verifica-sol.md), [F3-verifica-neon.md](revisioni/F3-verifica-neon.md)) e dal collaudo reale su emulatore ([F3-emulatore-sol.md](revisioni/F3-emulatore-sol.md)) sul ramo `f12/3-memoria` (HEAD `c1f98ff`).

## Regole vincolanti (nessuna eccezione)

1. **Solo nel worktree `D:\t3-worktrees\pampai\f12-3`** (ramo `f12/3-memoria`, build root `D:/pampai-build/f12-3`). Leggi sempre prima `docs/piano-4.0/brief-comune.md`.
2. **`engine/` intatto:** non modificare alcun file sotto `engine/` né `engine.properties`.
3. **Schema Room v8 intatto:** `PAMPAI_DB_VERSION = 8`, `core-assistant/schemas/.../8.json` byte-identico, nessuna nuova colonna o tabella sulle `@Entity` Room (se serve stato persistente di provenienza, usa `SharedPreferences` o file dedicato in `noBackupFilesDir`/`filesDir`).
4. **Test rossi prima, poi fix:** scrivi prima i test che riproducono R1–R12 e verificali **ROSSI** con `gradle-slots` (commit dedicato dei soli test rossi); poi implementa i fix e fai girare la suite completa.
5. **Nomi metodi di test brevi (< 50 caratteri)** per il limite di percorso Windows (260 caratteri).
6. **Build Gradle solo tramite `gradle-slots`** (`mcp_gradle-slots_gradle_prepare`, `--max-workers=2`, stima onesta, mai in parallelo).
7. **Nessun `git push`, nessuna pubblicazione, nessun segreto/chiave reale stampato o letto** (`local.properties` mai letto né stampato).

---

## Elenco completo dei fix (R1–R12)

### R1 — Grave (regressione C2/C12, Neon G1) · Escludere un ricordo di chat normale non deve bloccare ClasseViva e Fluidify
- **Dove:** `MemoryRoomSync.kt:89-99`, `MemoryRepository.kt:316-325`, `ExclusionScopes.kt:30-37`.
- **Causa:** `MemoryRoomSync.excludedInResearch` scrive in `aria_exclusions` anche chiavi di chat normali (`scuola.classe`, `cibo.dieta`, `casa.citta`, ecc.) con `grantId = null`. In `ExclusionScopes.blocksRead`, `family(e.field) ?: return true` blocca allora **tutte** le letture, i rinnovi, i turni con profilo e perfino `ResearchSources.connect` di ClasseViva e Fluidify.
- **Fix:** in `MemoryRoomSync.excludedInResearch`, scrivi in `aria_exclusions` **solo** se l'esclusione riguarda davvero la ricerca (`exclusion.grant != null`, `exclusion.record != null`, oppure il `field` è riconosciuto da `ExclusionScopes.family(field) != null` o corrisponde a un fatto con prove di ricerca in `aria_profile`). Mai scrivere chiavi puramente di chat con `grantId == null`.
- **Test rosso → verde:** `forget(id, exclude = true)` su un ricordo di chat con chiave `cibo.dieta` → `DurableFoundation.readAllowed`, `ResearchSources.connect` e una ricerca su `fluidify.history_records` e `cv.grades` continuano a passare; invece escludere un campo di ricerca (`fluidify.history_records`) continua a bloccare quel campo.

### R2 — Grave (C2, Sol #1 + Neon G2 + Neon P6 + Sol emulatore Profilo) · Coerenza totale `aria_profile` ↔ `AiMemoryBook` e pulizia UI Profilo
- **Dove:** `MemoryRepository.kt:244-272,441-471`, `MemoryRoomSync.kt:50-54`, `AssistantEngine.kt:464-471`, `ProfileRoute.kt:71-73,95-97`.
- **Cause:**
  1. Su `OutcomeUpdated` (`rememberResearch` e `answer`), il book sostituisce il ricordo tenendo lo stesso `id`, mentre `aria_profile` lascia `ACTIVE` anche il vecchio `ProfileItem`.
  2. Su `MemoryRepository.undo(noticeId)` di un aggiornamento, `before.filter { it.id !in after }` è vuoto (perché `id` non cambia!) → la versione annullata resta `ACTIVE` in `aria_profile` e rientra in `ResearchProfile.retrieve` e nel prompt via `promptBlockWithout`.
  3. `MemoryRoomSync.supersededInResearch` ignora `USER_STATEMENT` → correggere dalla pagina Memoria un dato inserito dal Profilo lascia il vecchio `USER_STATEMENT` `ACTIVE` in `aria_profile` e nel prompt.
  4. `AssistantEngine.kt:464` inietta `promptBlockWithout` anche quando la cassaforte è `Ready`, lasciando filtrare righe di `aria_profile` non presenti (o sostituite) nel book.
  5. `ProfileRoute.kt:71,73` mostra i `PENDING` (che finiscono nell'`else` «Da aggiornare · non utilizzabile») e `MemoryRepository.exclude` lascia `PENDING` le corrispondenti righe di `aria_profile`; inoltre `ProfileRoute.kt:71` e `:82` mostrano due card consecutive entrambe con titolo «Da sapere».
- **Fix:**
  - Su `OutcomeUpdated` (in `rememberResearch` e `answer`), marca `SUPERSEDED` i precedenti `ProfileItem` `ACTIVE` dello stesso campo prima di attivare il nuovo.
  - In `MemoryRepository.undo`, rileva anche i ricordi cambiati a parità di `id` (`now == null || now.text != old.text || now.value != old.value`): marca `FORGOTTEN` in `aria_profile` la versione annullata e riattiva/riallinea la versione ripristinata nel book (se presente).
  - In `MemoryRoomSync.supersededInResearch`, supera/aggiorna anche il corrispondente `USER_STATEMENT` in `aria_profile` quando corretto dalla pagina Memoria.
  - In `AssistantEngine.kt:464`, quando la cassaforte è `Ready`, non lasciare che `aria_profile` reinserisca nel prompt fatti assenti o contraddetti dal book vivo (mantieni il blocco del profilo solo per fatti effettivamente vivi nel book, oppure solo in fallback quando la cassaforte non è pronta, preservando tutti i controlli `TurnPrivacy` sulle fonti/prove).
  - In `ProfileRoute.kt:71,73`, escludi `PENDING` (oltre a `FORGOTTEN` e `SUPERSEDED` dove opportuno; verifica i test di `ProfileRoute`/`ProfileViewModel` così da non rompere eventuali righe `SUPERSEDED` attese!) e in `MemoryRepository.exclude` chiudi anche eventuali `PENDING` corrispondenti in `aria_profile` (`FORGOTTEN`). Dai alla card di profilo vuoto (`ProfileRoute.kt:71`) un titolo distinto (es. `"Come iniziare"`) così non compaiono due card adiacenti entrambe intitolate «Da sapere».
- **Test rossi → verdi:** (a) aggiornamento `OutcomeUpdated` (A → B) + `undo` → B sparisce da `aria_profile`, `ResearchProfile.retrieve` e prompt reale del motore, mentre A è coerente nei due store; (b) `OutcomeUpdated` senza undo → A non rientra nel prompt accanto a B, e «Dimentica» su B non fa risorgere A; (c) correzione da pagina Memoria di un `USER_STATEMENT` creato da `ResearchProfile.correct` → vecchio valore assente da `retrieve` e dal prompt; (d) `PENDING` nascosto/non mostrato come «Da aggiornare» in Profilo e pulito su `exclude`.

### R3 — Grave (C2, Sol #2) · `ResearchProfile.correct` atomico rispetto al book, `forget` senza esclusione involontaria, `forgetKey` nel journal se illeggibile
- **Dove:** `ResearchProfile.kt:156,186,277`, `DurableFoundation.kt:334,353`, `MemoryRepository.kt:342`.
- **Cause:**
  1. `ResearchProfile.correct` muta Room prima di scrivere nel book; `syncMemory` ingoia errori di scrittura e non controlla `OutcomeLimitReached`/rifiuti del book, restituendo comunque `Saved`.
  2. `ResearchProfile.forget` passa da `foundation.forget` → `exclude`, scrivendo un record `forget:…` in `aria_exclusions` che impedisce futuri apprendimenti anche se l'utente aveva chiesto solo «Dimentica».
  3. Se la cassaforte è `Unreadable`, `MemoryRepository.forgetKey` esce subito senza registrare alcun intento nel `MemoryJournal`.
- **Fix:**
  - In `ResearchProfile.correct`: se la cassaforte è leggibile, scrivi/valida l'esito del book **prima** di confermare `Saved` (o esegui rollback / restituisci errore su eccezione o esito di rifiuto come `OutcomeLimitReached`). Non ingoiare fallimenti di scrittura in `syncMemory`.
  - In `ResearchProfile.forget`: separa «dimentica campo» (che marca `FORGOTTEN` i fatti e dimentica nel book **senza** scrivere un'esclusione in `aria_exclusions`, lasciando il campo nuovamente apprendibile) da «escludi campo».
  - Aggiungi `MemoryIntent.FORGET_KEY` in `MemoryJournal` / `MemoryRoomSync.apply`, così `MemoryRepository.forgetKey` registra l'intento anche a cassaforte `Unreadable` e lo applica prima di `Ready`.
- **Test rossi → verdi:** (a) errore di scrittura o `OutcomeLimitReached` su `ResearchProfile.correct` non restituisce `Saved` e non lascia Room divergente; (b) `ResearchProfile.forget` rimuove la dichiarazione ma **non** inserisce esclusioni e il campo resta apprendibile; (c) `forgetKey` con cassaforte `Unreadable` registra l'intento e lo applica alla `retryOpen()`.

### R4 — Grave (C3/C7, Sol #3 + Neon M1 + Neon P2 + Neon P4) · Controllo `aria_grants` su prompt/fence, journal prima della scrittura su revoca, `lastTurnSafe` con ricordi di fonte
- **Dove:** `MemoryRepository.kt:195-208,356-386,570-571`, `ResearchSources.kt:170-195`, `AssistantEngine.kt:589,739-750,1166-1188`.
- **Fix:**
  1. In `MemoryRepository.prompt(question)` e `AssistantEngine.memoryFenced`: verifica che **tutti** i `grant` presenti in `memory.evidence` risultino ancora `enabled` in `aria_grants` (e ricontrolla anche dopo lo stream prima di `conversations.complete`, bloccando la consegna/salvataggio se un grant è stato revocato nel frattempo).
  2. In `MemoryRepository.forgetFromGrant`, `forgetFromApp`, `forgetAll`, `setAppBlocked`, `forgetKey`: registra l'intento in `MemoryJournal` **prima** di mutare il book (anche quando la cassaforte è `Ready`) e rimuovilo dal journal solo dopo che la scrittura sul book riesce (così un `IOException`/disco pieno o crash a metà non perde mai una revoca!).
  3. A cassaforte `Unreadable`, `forgetAll()` e `forgetFromApp()` devono comunque aggiornare subito `aria_profile` (e `memories`) in Room prima di tornare, così `ResearchProfile.retrieve` non espone fatti dimenticati.
  4. In `MemoryRepository.kt:570` (`readOnly`), passa `archiveOf(v)` anziché `null` a `v.journal.forgetAllPending(...)` (Neon P2).
  5. In `AssistantEngine.kt:589` (C7): se `sourcedInPrompt.isNotEmpty()`, imposta `lastTurnSafe = false` (e passa le prove dei ricordi di fonte anche ai controlli di privacy del turno) così una risposta che ha citato un fatto di ricerca nel prompt generico non diventa mai `previousAnswer` per l'estrattore.
  6. In `AssistantEngine.kt:739-750` (`keepCached`, Neon P4): conserva `lastTurnSafe` solo se `prev?.leafId == turn.historyLeafId`.
- **Test rossi → verdi:** (a) revoca in `aria_grants` con scrittura book fallita → intento salvato nel journal, `memory.prompt` e `memoryFenced` non mandano il fatto (e verifica con payload effettivamente non vuoto!); (b) `forgetAll`/`forgetFromApp` a cassaforte `Unreadable` → `ResearchProfile.retrieve` vuoto subito; (c) `readOnly` con `FORGET_ALL` pendente su altro archivio non nasconde i ricordi dell'archivio corrente; (d) turno con ricordo di fonte nel prompt generico (senza profilo mirato né tool) + revoca → risposta esclusa da `previousAnswer`; (e) `keepCached` dopo cambio ramo non eredita `lastTurnSafe`.

### R5 — Grave (C3/C5, Sol #4) · Chiusura della gara fra `retryOpen()` e revoche su `MemoryJournal` + journal corrotto fail-closed
- **Dove:** `MemoryVault.kt:128,138,185-224`, `MemoryJournal.kt:64`, `MemoryRepository.kt:380,564`.
- **Causa:** mentre `retryOpen()` ha già letto `journal.intents(archive)` e lo sta applicando, `ensureOpen()` restituisce subito il vecchio `Unreadable` senza prendere `mutex`, permettendo a una revoca concorrente di scrivere nel journal e restare inapplicata quando `retryOpen()` pubblica `Ready`. Inoltre un file `MemoryJournal` corrotto/indecodificabile viene trattato come vuoto.
- **Fix:**
  - Serializza la registrazione/applicazione delle revoche durevoli con lo stesso `mutex` di `MemoryVault` (es. helper `MemoryVault.recordOrApplyDurable(...)` che sotto `mutex` o applica sul book `Ready` con journal write-ahead, o accoda nel journal se non `Ready`), e in `openLocked` drena il journal dentro lo stesso `mutex` fino a pubblicazione di `Ready`.
  - In `MemoryJournal`: se il file esiste ed è corrotto/indecodificabile, **non** trattarlo come vuoto: lancia un'eccezione così `openLocked` resta/torna `Unreadable` (fail-closed) invece di pubblicare `Ready` perdendo possibili revoche.
- **Test rossi → verdi:** (a) gara deterministica con `CompletableDeferred`: sospendi `retryOpen()` durante l'applicazione del journal, lancia `forgetFromGrant` in parallelo, sblocca `retryOpen()` → quando `Ready` è pubblicato il ricordo revocato **non** è presente; (b) file `MemoryJournal` reale su disco con riavvio e file corrotto → `openLocked` non pubblica `Ready`.

### R6 — Grave (C1/C5, Sol #5 + Neon M2 + Sol C1 + Neon P3) · Rilevazione perdita cassaforte in sola lettura (senza sentinella mutante) + `commit() == false`
- **Dove:** `MemoryMigrationStartupStep.kt:150-155,183-192,227,294`.
- **Causa:** `importLegacy(listOf(SENTINEL))` committa `"room7:-1"` nel book vuoto **prima** di cancellare i segni `7` nelle prefs; un crash in mezzo lascia il book vuoto bloccato per sempre. Inoltre `prefs.edit().putInt(...).commit() == false` alle righe 227 e 294 non imposta `BLOCKED_WRITE_FAILED`, e alla prima apertura `migrateWith` gira due volte.
- **Fix:**
  - Sostituisci la sonda mutante `SENTINEL` con un rilevamento **puramente in sola lettura**: quando `memoriesDone || profileDone`, verifica senza mutare il book se la cassaforte appare persa/svuotata rispetto ai dati attivi in Room (es. `book.memories.value.isEmpty()` mentre `db.memories().listActiveForMigration()` o `aria_profile` `ACTIVE` hanno righe non vuote, oppure `book.exclusions.value.isEmpty()` mentre `aria_exclusions` ha esclusioni mappate). In tal caso, **rimuovi prima i segni `7` in `prefs` con `commit()`** (se `commit() == false` → `BLOCKED_WRITE_FAILED`), poi esegui normalmente Passaggio A e Passaggio B (non usare più `SENTINEL`!).
  - Se qualsiasi `prefs.edit()...commit()` restituisce `false` (rimozione o scrittura di `memoriesKey`/`profileKey`), imposta `blockedReason = BLOCKED_WRITE_FAILED` e non segnare il passo come completato.
  - Evita la doppia esecuzione inutile di `migrateWith(book)` quando `vault.ensureOpen()` lo ha già appena eseguito come preparatore nella stessa chiamata `migrateIfReady()` (Neon P3).
- **Test rossi → verdi:** (a) simulazione crash subito prima della rimozione prefs con cassaforte persa: al riavvio successivo il book vuoto non è stato contaminato e reimporta regolarmente tutte le righe attive di Room; (b) `SharedPreferences.Editor.commit()` che restituisce `false` → `blockedReason == BLOCKED_WRITE_FAILED`; (c) singola esecuzione di `migrateLocked` alla prima apertura.

### R7 — Grave (C5, Sol #6) · Difesa archivio sospetto su tutti gli ingressi di `MemoryVault` e nessun `Ready` se un preparatore fallisce
- **Dove:** `MemoryVault.kt:185-224`, `MemoryMigrationStartupStep.kt:127-160`, `MemoryRepository.kt:200`, `MemoryViewModel.kt:75`.
- **Causa:** (1) Se `MemoryMigrationStartupStep` esce per archivio sospetto senza aprire la cassaforte, qualsiasi altro chiamante (`MemoryRepository`, `MemoryViewModel`, `MemoryInboxHandle`, `AssistantEngine`) chiama `vault.ensureOpen()` e apre comunque `AiMemoryBook.open()` (che esegue `maintain()`). Anche con entrambi i segni a `7`, il passo saltava la difesa iniziale. (2) Se un preparatore termina con `write_failed` o `verify_failed`, `openLocked` pubblicava comunque `MemoryVaultState.Ready`.
- **Fix:**
  - Aggiungi un guardiano `beforeOpenGuard` su `MemoryVault` (registrato in modo che sia attivo anche prima/fuori da `MemoryMigrationStartupStep.run()`, p.es. collegato nel costruttore/modulo Hilt o registrato all'avvio): `openLocked()` controlla tutti i guardiani **prima** di chiamare `opener(archive)`. Se la difesa segnala un archivio sospetto (avviso recupero aperto o `memories` vuota con storia/archivio sospetto — anche se i segni nelle prefs dicono `7`!), `openLocked()` **non chiama `opener(archive)`** e non pubblica `Ready`.
  - Fai restituire un esito/eccezione ai preparatori in `MemoryVault`: se `MemoryMigrationStartupStep` finisce con `BLOCKED_WRITE_FAILED` o `BLOCKED_VERIFY_FAILED`, `openLocked()` chiude `opened` e passa a `MemoryVaultState.Unreadable` (mai `Ready` con un book incompleto!). Verifica che `BLOCKED_UNMAPPED_EXCLUSIONS` continui a rispettare i test esistenti di `MemoryDefensesTest` e `MemoryVaultFixTest` (Passaggio A riuscito, banner visibile per chiarire nel Profilo).
- **Test rossi → verdi:** (a) su archivio sospetto (anche con segni a `7`), chiamare direttamente `MemoryRepository.prompt` o `MemoryViewModel` / `vault.ensureOpen()` provoca **0 chiamate** a `opener(archive)`; (b) preparatore che fallisce con `write_failed` → `vault.state.value` è `Unreadable` (non `Ready`), e il fallback in sola lettura resta attivo finché `retryOpen()` non riesce.

### R8 — Grave (C6, Sol #7 + Neon P7) · Gemelli deduplicati in Room dopo «Correggi» + «Dimentica»
- **Dove:** `MemoryRoomSync.kt:26-48`.
- **Causa:** importando due righe Room identiche, il book tiene un solo `legacy-<id>`. `MemoryRoomSync.corrected(id, newText)` aggiorna solo `legacy-<id>`. Se poi si fa «Dimentica» sul testo corretto, il gemello ha ancora il testo vecchio e resta `forgotten = 0` (visibile in fallback o reimportabile dopo perdita della cassaforte).
- **Fix:** in `MemoryRoomSync.corrected(id, text)`, prima di aggiornare la riga `legacy-<id>`, leggi il suo `oldKey = textKey(row.text)` e aggiorna al nuovo `text` **tutte** le righe attive in `memories` che hanno `id == legacy || textKey(it.text) == oldKey`. Così gemelli e originale restano allineati sia in fallback sia su una successiva `forgotten(...)`.
- **Test rosso → verde:** due righe Room identiche → `importLegacy` → `correct` → `forget` → entrambe le righe Room risultano `forgotten = 1` e nessuna riappare in sola lettura né dopo reimport.

### R9 — Medio (C8, Sol #8 + Neon P1) · Finestra dopo `afterReply` fino a commit/outbox e ripresa outbox all'avvio
- **Dove:** `AssistantEngine.kt:294,1099-1157`, `ConversationsRepository.kt:323,793`.
- **Fix:**
  1. In `ConversationsRepository.appendMemoryNotices`: restituisci `Boolean` (`true` solo se il messaggio esiste ancora ed è stato aggiornato; `false` se la chat/messaggio è stato cancellato).
  2. In `AssistantEngine.afterTurn`: riduci e proteggi la finestra fra il controllo `isOnActivePath` dopo `afterReply` e `book.afterTurn`: ricontrolla `isOnActivePath` subito dopo il commit (e se `appendMemoryNotices` torna `false` o il ramo/chat è cambiato/eliminato durante il tratto `NonCancellable`), **annulla immediatamente** nel book gli avvisi appena creati (`book.undo` / `book.answer(accept = false)`) e pulisci l'outbox così nessun ricordo orfano sopravvive!
  3. Scrivi nell'outbox appena ottenuto il risultato del book (o persisti l'intento recuperabile prima del rientro) e chiama `replayOutboxOnce()` **anche** all'avvio / caricamento della chat (non solo al prossimo invio di una domanda), marcando `outboxReplayed = true` **solo dopo** il successo (non prima del `try`, così un errore transitorio permette il ritentativo!).
- **Test rossi → verdi:** (a) barriera deterministica dopo `afterReply` prima di `remember`: cancellazione chat / cambio ramo in quel punto → nessun ricordo/proposta superstite nel book; (b) outbox con avviso pendente dopo crash simulato → ripreso all'apertura/avvio senza dover inviare una nuova domanda, e ritentato se la prima chiamata fallisce.

### R10 — Medio (C9/C10, Sol #9 + Neon P5) · Chiusura sessione overlay su `onHide`/`onDestroy` e disattivazione «Annulla» dopo «Correggi» al riavvio
- **Dove:** `SessionController.kt:108,183,228`, `PampaiSession.kt:275`, `ChatViewModel.kt:319-335`.
- **Fix:**
  1. Chiama `onSessionClosed` anche quando l'overlay viene nascosto (`onHide` se c'era una conversazione attiva) e in `PampaiSession.onDestroy()`, così lo snapshot D4 non sopravvive mai alla chiusura/scomparsa dell'overlay né dopo una dimenticanza fatta nell'app principale.
  2. In `ChatViewModel.MemoryCards` (`:327`): quando riconcili `memoryNoticesJson` con il book leggibile a live notices vuoti (dopo riavvio), se per un `memoryId` il ricordo vivo esiste ma è stato modificato (`live.edited || live.text != card.text`), marca la card come superata/stale (disabilitando «Annulla», che il book rifiuterebbe per revisione cambiata).
- **Test rossi → verdi:** (a) `onHide` e `onDestroy` dell'overlay invocano `onSessionClosed` e svuotano lo snapshot D4 della conversazione; (b) ricordo salvato con card in chat → «Correggi» sul ricordo → ricreazione del `ChatViewModel` (simulazione riavvio) → la card non offre più «Annulla».

### R11 — Grave (C11, Sol #10 + Neon M3) · Provenienza `share` preservata su rigenerazione, su morte del processo e azzerata su `startVoice`
- **Dove:** `ChatViewModel.kt:217,556-573,862`, `ChatComposer.kt:114`, `AssistantEngine.kt:422`, `AssistantRuntime.kt:92`.
- **Cause:**
  1. `ChatViewModel.regenerate` costruisce `AssistantRequest` con `source = "app"` di default → rigenerare la risposta a un testo condiviso fa partire il dopo-turno su testo di terzi!
  2. `draftSource` è un campo volatile in `ChatViewModel`, mentre `ComposerState.Saver` salva solo `text` → dopo morte del processo la bozza condivisa riparte come `"app"`.
  3. `ChatViewModel.startVoice()` usa `draftSource` ma non lo riporta a `SOURCE_APP` → il turno testuale successivo eredita `"share"`.
- **Fix:**
  1. Persisti gli ID dei messaggi utente nati con `source == "share"` in un piccolo archivio durevole (es. `SharedPreferences` `pampai_memory_provenance`, pulito alla cancellazione della conversazione — **senza toccare lo schema Room v8!**). Quando `AssistantEngine` gestisce `Anchor.Regenerate` su `question.id`, considera il turno `shareUnconfirmed` se `request.source == "share"` **oppure** se `question.id` è marcato come condiviso! (Passa anche `source = "share"` da `ChatViewModel.regenerate` se noto.)
  2. Salva `draftSource` in `SavedStateHandle` (con valore predefinito `SavedStateHandle()` per compatibilità con i test esistenti) e/o in `ComposerState.Saver` insieme a `text`, così sopravvive a ricreazione/morte del processo.
  3. In `ChatViewModel.startVoice()`, riporta `draftSource = SOURCE_APP` quando l'ascolto viene effettivamente avviato.
- **Test rossi → verdi:** (a) invio testo condiviso (`source = "share"`) → `regenerate` della risposta → `afterTurn` bloccato (0 chiamate all'estrattore); (b) ripristino della bozza da `SavedStateHandle`/`ComposerState.Saver` conserva `source = "share"`; (c) `startVoice()` azzera `draftSource` così il messaggio testuale successivo torna `"app"`.

### R12 — Medio (C12, Sol #11 + Neon P8) · Blocco app su inferenze multi-app, «Dimentica l'app» atomico e igiene test
- **Dove:** `ResearchRunner.kt:391`, `MemoryRepository.kt:244`, `MemoryRoomSync.kt:140`, `MemoryViewModel.kt:196`, `MemoryVaultFixTest.kt`, `MemoryAfterTurnAndD4Test.kt`.
- **Fix:**
  1. Un'inferenza da più app imposta `source.app = null`. Controlla `proposal.evidence.mapNotNull { it.app }` (oltre a `source.app`) contro `blockedApps` sia in `MemoryRepository.rememberResearch`, sia in `MemoryRepository.answer(accept = true)`, sia in `MemoryRoomSync.setAppBlocked` (chiudendo tutte le domande `pending` le cui prove includono l'app bloccata!).
  2. Aggiungi `MemoryRepository.forgetAndBlockApp(app)` e fallo chiamare da `MemoryViewModel.forgetFromApp` così rimozione e blocco avvengono in un'unica operazione coordinata (Room + journal + book).
  3. Igiene test (Neon P8): aggiungi un controllo diretto su `MemoryVault.sectionFor(...)` in `MemoryVaultFixTest` e asserisci `res.answer != null` nei turni 1–6 di `MemoryAfterTurnAndD4Test.afterTurnBlockedOnAllGuardsAndExternalApp`.
- **Test rossi → verdi:** (a) inferenza con prove da due app (`com.a`, `com.b`) con `com.b` bloccata → bloccata in pubblicazione, chiusa se già pendente al momento del blocco, e rifiutata anche su `answer(accept = true)`; (b) `forgetAndBlockApp` rimuove e blocca insieme; (c) test `sectionFor` e `res.answer != null`.

---

## Verifiche obbligatorie prima di chiudere

1. **Test rossi prima dei fix**, verificati con `gradle-slots` e committati separatamente.
2. **Suite completa obbligatoria** via `gradle-slots` (`--rerun` sui 3 moduli test + `assembleDebug` + `assembleProva` + `processReleaseManifest`):
   ```
   :core-assistant:testDebugUnitTest :feature-assistant:testDebugUnitTest :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleProva :app:processReleaseManifest --max-workers=2
   ```
3. **Conteggio reale su tutti gli XML** in `D:\pampai-build\f12-3\*\test-results\testDebugUnitTest\TEST-*.xml`: zero `failure`, zero `error`, zero `skipped`, timestamp tutti successivi all'ultimo commit di codice.
4. **Firma APK verificata** con `apksigner verify --verbose --print-certs` sia su `app-debug.apk` sia su `app-prova.apk` (con SHA-256 aggiornati).
5. **Integrità:** `engine/` intatto (`git diff -- engine` vuoto), `8.json` byte-identico (`PAMPAI_DB_VERSION = 8`), `engine-doctor.ps1` verde.
6. **Rapporto finale:** scrivi `docs/piano-4.0/F3-correzioni-2-report.md` con tabella R1–R12 (test rosso prima → fix → test verde dopo), numeri XML reali, SHA-256/firma APK e commit eseguiti. Committa tutto sul ramo `f12/3-memoria`, **senza fare `git push`**.
